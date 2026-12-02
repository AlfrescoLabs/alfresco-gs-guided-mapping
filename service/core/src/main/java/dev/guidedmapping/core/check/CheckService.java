package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import dev.guidedmapping.core.check.result.CheckResult;
import dev.guidedmapping.core.check.result.CountView;
import dev.guidedmapping.core.check.result.Flag;
import dev.guidedmapping.core.check.result.FlagTarget;
import dev.guidedmapping.core.check.result.MappingCheck;
import dev.guidedmapping.core.check.result.PreviewItem;
import dev.guidedmapping.core.model.AcceptedFlag;
import dev.guidedmapping.core.model.ContentTypeRow;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.ReviewStatus;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.model.WorkingState;
import dev.guidedmapping.core.suggest.NameNormaliser;
import dev.guidedmapping.core.targets.TargetType;
import dev.guidedmapping.core.targets.TargetTypes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs one check of the working state against one connection. */
public final class CheckService {

    public enum Mode {
        REVIEW,
        EXPORT
    }

    /** One check request. {@code state} is the raw JSON, so it can be validated first. */
    public record Request(
            int revision, Mode mode, String baselineSampleId, List<Source> earlierSources, JsonNode state) {}

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final int PREVIEW = 10;

    private final TargetTypes targets;
    private final SchemaValidator validator;
    private final FlagEngine flags;
    private final RandomGenerator random;
    private final int sampleSize;
    private final boolean secondaryChildrenNote;

    public CheckService(
            TargetTypes targets,
            SchemaValidator validator,
            FlagEngine flags,
            RandomGenerator random,
            int sampleSize,
            boolean secondaryChildrenNote) {
        this.targets = targets;
        this.validator = validator;
        this.flags = flags;
        this.random = random;
        this.sampleSize = sampleSize;
        this.secondaryChildrenNote = secondaryChildrenNote;
    }

    /** Validates the state and returns it with row 0 of every mapping regenerated. */
    public WorkingState validated(JsonNode state, RepositorySchema schema) {
        if (!validator.validateWorking(state).isEmpty()) {
            throw new RepositoryException(ErrorCode.INVALID_STATE, "Working state does not match its schema");
        }
        WorkingState parsed = MAPPER.treeToValue(state, WorkingState.class);
        List<String> typeNames = schema.types().stream().map(TypeItem::qname).toList();
        List<WorkingMapping> mappings = parsed.mappings().stream()
                .map(mapping -> withRowZero(mapping, typeNames))
                .toList();
        return new WorkingState(parsed.formatVersion(), parsed.generatedAt(), parsed.repository(), mappings);
    }

    private WorkingMapping withRowZero(WorkingMapping mapping, List<String> typeNames) {
        Optional<TargetType> target = targets.byName(mapping.targetContentType());
        if (target.isEmpty()) {
            return mapping;
        }
        List<PropertyRow> rows = new ArrayList<>();
        rows.add(ContentTypeRow.build(target.get(), typeNames));
        mapping.properties().stream().filter(row -> !row.markedGenerated()).forEach(rows::add);
        return new WorkingMapping(
                mapping.id(),
                mapping.targetContentType(),
                mapping.source(),
                rows,
                mapping.acceptedFlags(),
                mapping.status(),
                mapping.reasonKey(),
                mapping.reasonParams(),
                mapping.editedBy(),
                mapping.rev());
    }

    public CheckResult check(Request request, CheckContext context) {
        RepositorySchema schema = context.schema();
        WorkingState state = validated(request.state(), schema);
        SchemaIndex index = new SchemaIndex(schema);
        ReferenceChecker references = new ReferenceChecker(context, index, true);
        Set<String> earlier = new HashSet<>(context.earlierSourceKeys());
        request.earlierSources().forEach(source -> earlier.add(SourceConverter.key(source)));
        List<WorkingMapping> mappings = state.mappings();
        Map<String, Integer> idCounts = new HashMap<>();
        mappings.forEach(mapping -> idCounts.merge(mapping.id(), 1, Integer::sum));

        List<Analysis> analyses = new ArrayList<>();
        for (int i = 0; i < mappings.size(); i++) {
            analyses.add(analyse(i, mappings.get(i), references, index, earlier, idCounts));
        }
        boolean export = request.mode() == Mode.EXPORT;
        Sample sample = null;
        List<String> notes = new ArrayList<>();
        List<CheckResult.ResetFlag> resets = new ArrayList<>();
        if (export) {
            Map<String, CountResult> counts = counts(analyses, context);
            sample = context.sampleOrTake(() -> context.connector().sample(context.settings(), sampleSize, random));
            SampleMatcher matcher = new SampleMatcher(index);
            for (Analysis analysis : analyses) {
                measure(analysis, counts, sample, matcher, index, context);
            }
            overlaps(analyses, new OverlapDetector(index));
            notes(analyses, schema, sample, notes);
        }
        boolean reset = export
                && request.baselineSampleId() != null
                && !request.baselineSampleId().equals(sample.sampleId());
        List<MappingCheck> results = new ArrayList<>();
        int open = 0;
        for (Analysis analysis : analyses) {
            MappingCheck result = result(analysis, reset, resets);
            open += result.openCount();
            results.add(result);
        }
        return new CheckResult(
                request.revision(),
                sample == null ? null : sample.sampleId(),
                sample == null ? null : sample.items().size(),
                sample == null ? null : sample.total(),
                sample == null ? null : sample.method().name().toLowerCase(java.util.Locale.ROOT),
                open,
                resets,
                notes,
                sample != null && sample.method() == Sample.Method.OFFSET
                        ? context.settings().sampleOffsetLimit()
                        : null,
                results);
    }

    /** Everything known about one mapping during a check. */
    private static final class Analysis {
        final int index;
        final WorkingMapping mapping;
        final List<Flag> flags = new ArrayList<>();
        boolean sourceFound;
        ReferenceChecker.Resolved resolved;
        PropertyItem sourceProperty;
        String display;
        NeutralSource neutral;
        CountView count;
        List<SampleItem> matched = List.of();
        boolean indexCount;

        Analysis(int index, WorkingMapping mapping) {
            this.index = index;
            this.mapping = mapping;
        }
    }

    private Analysis analyse(
            int position,
            WorkingMapping mapping,
            ReferenceChecker references,
            SchemaIndex index,
            Set<String> earlier,
            Map<String, Integer> idCounts) {
        Analysis analysis = new Analysis(position, mapping);
        if (mapping.status() == ReviewStatus.SUGGESTED) {
            analysis.flags.add(flags.notReviewed());
        }
        if (idCounts.getOrDefault(mapping.id(), 0) > 1) {
            analysis.flags.add(flags.duplicateId(mapping.id()));
        }
        if (targets.byName(mapping.targetContentType()).isEmpty()) {
            analysis.flags.add(flags.unknownReference(
                    FlagTarget.target(mapping.targetContentType()), mapping.targetContentType()));
        }
        analysis.resolved = references.source(mapping.source());
        analysis.sourceFound = analysis.resolved.found();
        if (mapping.source() instanceof Source.PropertySource property) {
            analysis.sourceProperty = references.property(property.property()).orElse(null);
        }
        analysis.display = display(mapping.source(), analysis.resolved, analysis.sourceProperty, index);
        if (!analysis.sourceFound) {
            if (earlier.contains(SourceConverter.key(mapping.source()))) {
                analysis.flags.add(flags.missingSource(analysis.display));
            } else {
                analysis.flags.add(flags.unknownReference(FlagTarget.source(analysis.display), analysis.display));
            }
        }
        Set<String> seenTargets = new HashSet<>();
        for (PropertyRow row : mapping.userRows()) {
            if (references.property(row.sourceProperty()).isEmpty()) {
                analysis.flags.add(
                        flags.unknownReference(FlagTarget.property(row.sourceProperty()), row.sourceProperty()));
            }
            if (!seenTargets.add(row.targetProperty())) {
                analysis.flags.add(flags.duplicateTarget(row.targetProperty()));
            }
        }
        return analysis;
    }

    private static String display(
            Source source, ReferenceChecker.Resolved resolved, PropertyItem property, SchemaIndex index) {
        return switch (source) {
            case Source.LocationSource location ->
                resolved.item() instanceof LocationItem item ? item.display() : location.path();
            case Source.TypeSource type -> type.contentType();
            case Source.TagSource tag -> tag.tag();
            case Source.CategorySource category -> category.path();
            case Source.PropertySource equals ->
                (property == null ? equals.property() : property.title()) + " = " + equals.value();
        };
    }

    private Map<String, CountResult> counts(List<Analysis> analyses, CheckContext context) {
        Map<String, CountResult> cache = context.countCache();
        List<NeutralSource> missing = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>();
        for (Analysis analysis : analyses) {
            if (!analysis.sourceFound) {
                continue;
            }
            NeutralSource neutral = SourceConverter.neutral(
                    analysis.mapping.source(), ReferenceChecker.nodeId(analysis.resolved), analysis.sourceProperty);
            analysis.neutral = neutral;
            boolean countable = switch (neutral.kind()) {
                case LOCATION -> neutral.nodeId() != null;
                case PROPERTY -> analysis.sourceProperty != null && analysis.sourceProperty.exactlyCountable();
                default -> true;
            };
            analysis.indexCount = countable;
            if (countable && !cache.containsKey(neutral.key()) && keys.add(neutral.key())) {
                missing.add(neutral);
            }
        }
        if (!missing.isEmpty()) {
            cache.putAll(context.connector().countExact(context.settings(), missing));
        }
        return cache;
    }

    private void measure(
            Analysis analysis,
            Map<String, CountResult> counts,
            Sample sample,
            SampleMatcher matcher,
            SchemaIndex index,
            CheckContext context) {
        if (!analysis.sourceFound) {
            analysis.count = new CountView(null, null, null, sample.items().size());
            return;
        }
        Set<String> categoryIds = Set.of();
        if (analysis.mapping.source() instanceof Source.CategorySource) {
            String id = ReferenceChecker.categoryId(analysis.resolved);
            if (id != null) {
                Set<String> subtree = new HashSet<>(index.categorySubtree(id));
                if (subtree.size() == 1
                        && index.category(((Source.CategorySource) analysis.mapping.source()).path())
                                .isEmpty()) {
                    context.connector().categorySubtree(context.settings(), id).stream()
                            .map(CategoryItem::id)
                            .forEach(subtree::add);
                }
                categoryIds = subtree;
            }
        }
        DataType type = analysis.sourceProperty == null ? null : analysis.sourceProperty.dataType();
        Predicate<SampleItem> predicate = matcher.predicate(analysis.mapping.source(), categoryIds, type);
        analysis.matched = sample.items().stream().filter(predicate).toList();
        long allWeight = sample.items().stream().mapToLong(SampleItem::weight).sum();
        long matchedWeight =
                analysis.matched.stream().mapToLong(SampleItem::weight).sum();
        long estimate = Estimator.estimate(matchedWeight, allWeight, sample.total());
        CountResult count = analysis.indexCount ? counts.get(analysis.neutral.key()) : null;
        if (count instanceof CountResult.Exact exact) {
            analysis.count =
                    new CountView(exact.count(), null, null, sample.items().size());
            if (exact.count() == 0) {
                analysis.flags.add(flags.noItems(analysis.mapping.source(), true));
            }
        } else {
            boolean unavailable = count instanceof CountResult.Unavailable;
            analysis.indexCount = false;
            analysis.count = new CountView(
                    null,
                    estimate,
                    unavailable ? Boolean.TRUE : null,
                    sample.items().size());
            if (analysis.matched.isEmpty()) {
                analysis.flags.add(flags.noItems(analysis.mapping.source(), false));
            }
        }
        for (PropertyRow row : analysis.mapping.userRows()) {
            Optional<PropertyItem> property = index.property(row.sourceProperty());
            String title = property.map(PropertyItem::title).orElse(row.sourceProperty());
            property.filter(item -> item.owner().kind() == PropertyOwner.Kind.TYPE)
                    .flatMap(item -> linkedTarget(item.owner().qname()))
                    .filter(owner -> !owner.equals(analysis.mapping.targetContentType()))
                    .ifPresent(owner -> analysis.flags.add(
                            flags.otherType(row.sourceProperty(), title, owner, analysis.mapping.targetContentType())));
            if (analysis.matched.size() >= flags.f3MinMatches()) {
                long withValue = analysis.matched.stream()
                        .filter(item -> SampleMatcher.hasValue(item, row.sourceProperty()))
                        .mapToLong(SampleItem::weight)
                        .sum();
                if ((double) withValue / matchedWeight < flags.f3MinShare()) {
                    analysis.flags.add(flags.rarelySet(
                            row.sourceProperty(), title, Estimator.sharePercent(withValue, matchedWeight)));
                }
            }
        }
    }

    /** The target linked to a repository type: explicit {@code repositoryTypes} first, else by name, in file order. */
    private Optional<String> linkedTarget(String typeQname) {
        for (TargetType target : targets.all()) {
            if (target.repositoryTypes().contains(typeQname)
                    || target.repositoryTypes().isEmpty() && target.matchesName(NameNormaliser.normalise(typeQname))) {
                return Optional.of(target.name());
            }
        }
        return Optional.empty();
    }

    private void overlaps(List<Analysis> analyses, OverlapDetector detector) {
        for (int i = 0; i < analyses.size(); i++) {
            for (int j = i + 1; j < analyses.size(); j++) {
                Analysis first = analyses.get(i);
                Analysis second = analyses.get(j);
                if (!first.sourceFound || !second.sourceFound) {
                    continue;
                }
                Source a = first.mapping.source();
                Source b = second.mapping.source();
                boolean overlap = detector.structural(a, b)
                        || !OverlapDetector.sameKind(a, b)
                                && first.matched.stream().anyMatch(second.matched::contains);
                boolean differs = !first.mapping.targetContentType().equals(second.mapping.targetContentType())
                        || !rowKeys(first.mapping).equals(rowKeys(second.mapping));
                if (!overlap || !differs) {
                    continue;
                }
                boolean contained = detector.covers(a, b);
                first.flags.add(
                        flags.overlap(second.mapping.id(), b, second.mapping.targetContentType(), j + 1, true, false));
                second.flags.add(flags.overlap(
                        first.mapping.id(), a, first.mapping.targetContentType(), i + 1, false, contained));
            }
        }
    }

    private static Set<String> rowKeys(WorkingMapping mapping) {
        Set<String> keys = new HashSet<>();
        mapping.userRows().forEach(row -> keys.add(row.sourceProperty() + ">" + row.targetProperty()));
        return keys;
    }

    private void notes(List<Analysis> analyses, RepositorySchema schema, Sample sample, List<String> notes) {
        if (sample.method() == Sample.Method.OFFSET) {
            notes.add("note.offsetLimit");
        }
        if (schema.approximateTotals() || sample.approximateTotal()) {
            notes.add("note.approximateTotal");
        }
        boolean locationIndex = analyses.stream()
                .anyMatch(a -> a.mapping.source() instanceof Source.LocationSource
                        && a.count != null
                        && a.count.index() != null);
        if (secondaryChildrenNote && locationIndex) {
            notes.add("note.secondaryChildren");
        }
        if (analyses.stream().anyMatch(a -> a.count != null && a.count.estimate() != null)) {
            notes.add("note.sampling");
        }
    }

    private MappingCheck result(Analysis analysis, boolean reset, List<CheckResult.ResetFlag> resets) {
        List<AcceptedFlag> accepted = new ArrayList<>(analysis.mapping.acceptedFlags());
        if (reset) {
            for (AcceptedFlag flag : analysis.mapping.acceptedFlags()) {
                boolean sampleBased = flag.code().equals("F3")
                        || flag.code().equals("F6")
                        || flag.code().equals("F1") && analysis.mapping.source() instanceof Source.PropertySource;
                if (sampleBased) {
                    accepted.remove(flag);
                    resets.add(new CheckResult.ResetFlag(
                            analysis.index, analysis.mapping.id(), flag.code(), flag.subject()));
                }
            }
        }
        List<Flag> result = analysis.flags.stream()
                .map(flag -> FlagEngine.applyAccepted(flag, accepted))
                .toList();
        int open = (int) result.stream().filter(Flag::open).count();
        Map<String, String> params = new LinkedHashMap<>();
        params.put("source", analysis.display);
        params.put("target", analysis.mapping.targetContentType());
        params.put("count", Integer.toString(analysis.mapping.userRows().size()));
        List<PreviewItem> preview = analysis.matched.stream()
                .limit(PREVIEW)
                .map(item -> preview(item, analysis.mapping))
                .toList();
        return new MappingCheck(
                analysis.index,
                analysis.mapping.id(),
                open == 0 ? "ready" : "toResolve",
                open,
                "export.description." + analysis.mapping.source().signal(),
                params,
                analysis.count,
                result,
                preview);
    }

    private static PreviewItem preview(SampleItem item, WorkingMapping mapping) {
        Map<String, String> values = new LinkedHashMap<>();
        for (PropertyRow row : mapping.userRows()) {
            Object value = item.properties().get(row.sourceProperty());
            values.put(row.targetProperty(), value == null ? "" : value.toString());
        }
        return new PreviewItem(item.name(), item.primaryPath(), values);
    }
}
