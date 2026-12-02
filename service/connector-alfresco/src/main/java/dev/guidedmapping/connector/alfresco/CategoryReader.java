package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.CategoryItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import tools.jackson.databind.JsonNode;

/** Reads the category tree: the Categories API first, the search fallback when it does not work. */
final class CategoryReader {

    static final String METHOD_KEY = "alfresco.categoryMethod";
    static final String API_METHOD = "api";
    static final String SEARCH_METHOD = "search";
    private static final int PARALLEL_READS = 4;
    private static final int MAX_PATH_DEPTH = 50;

    private CategoryReader() {}

    record Result(List<CategoryItem> categories, Integer cutAtLevel) {}

    /** Breadth-first from the root, or below {@code rootId}, within the node and depth caps. */
    static Result read(AlfrescoApi api, String rootId, String rootPath, int maxNodes, int maxDepth) {
        if (usesApi(api)) {
            return breadthFirst(api, rootId, rootPath, maxNodes, maxDepth);
        }
        return bySearch(api, rootPath, maxNodes, maxDepth);
    }

    private static boolean usesApi(AlfrescoApi api) {
        return api.settings()
                .session()
                .computeIfAbsent(METHOD_KEY, key -> {
                    var result =
                            api.getRaw(AlfrescoApi.API + "/categories/-root-/subcategories", Map.of("maxItems", "1"));
                    return result.isSuccess() ? API_METHOD : SEARCH_METHOD;
                })
                .equals(API_METHOD);
    }

    /**
     * One level at a time; the subcategory lists of one level are read in parallel (the transport limits the
     * number of open requests). Only nodes that report children are listed, which keeps large default trees
     * (for example Regions) cheap.
     */
    private static Result breadthFirst(AlfrescoApi api, String rootId, String rootPath, int maxNodes, int maxDepth) {
        List<CategoryItem> categories = new ArrayList<>();
        List<CategoryItem> parents = List.of(new CategoryItem(rootId, rootPath, null));
        int level = rootPath.isEmpty() ? 1 : rootPath.split("/").length + 1;
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_READS);
        try {
            while (!parents.isEmpty() && level <= maxDepth) {
                List<Future<List<Child>>> pending = new ArrayList<>();
                for (CategoryItem parent : parents) {
                    pending.add(pool.submit(() -> children(api, parent)));
                }
                List<CategoryItem> next = new ArrayList<>();
                for (Future<List<Child>> future : pending) {
                    for (Child child : get(future)) {
                        if (categories.size() >= maxNodes) {
                            return new Result(categories, level);
                        }
                        categories.add(child.item());
                        if (child.hasChildren()) {
                            next.add(child.item());
                        }
                    }
                }
                parents = next;
                level++;
            }
        } finally {
            pool.shutdownNow();
        }
        return new Result(categories, null);
    }

    private record Child(CategoryItem item, boolean hasChildren) {}

    private static List<Child> children(AlfrescoApi api, CategoryItem parent) {
        List<Child> children = new ArrayList<>();
        int skip = 0;
        JsonNode page;
        do {
            page = api.page(AlfrescoApi.API + "/categories/" + parent.id() + "/subcategories", Map.of(), skip);
            for (JsonNode entry : AlfrescoApi.entries(page)) {
                JsonNode node = entry.path("entry");
                String name = node.path("name").asText();
                String path = parent.path().isEmpty() ? name : parent.path() + "/" + name;
                CategoryItem item = new CategoryItem(
                        node.path("id").asText(), path, "-root-".equals(parent.id()) ? null : parent.id());
                // A missing field means unknown: list the node to be safe.
                children.add(new Child(item, node.path("hasChildren").asBoolean(true)));
            }
            skip += api.settings().limits().pageSize();
        } while (AlfrescoApi.hasMore(page));
        return children;
    }

    private static <T> T get(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException(ErrorCode.TIMEOUT, "category read interrupted");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new RepositoryException(ErrorCode.REPOSITORY_ERROR, "category read failed", e.getCause());
        }
    }

    private static Result bySearch(AlfrescoApi api, String rootPath, int maxNodes, int maxDepth) {
        List<CategoryItem> categories = new ArrayList<>();
        int skip = 0;
        JsonNode page;
        do {
            var body = AlfrescoApi.query(
                    "TYPE:\"cm:category\" AND PATH:\"/cm:categoryRoot/cm:generalclassifiable//*\"",
                    api.settings().limits().pageSize(),
                    skip);
            body.putArray("include").add("path");
            page = api.search(body);
            for (JsonNode entry : AlfrescoApi.entries(page)) {
                JsonNode node = entry.path("entry");
                String parentPath = node.path("path").path("name").asText();
                String path = categoryPath(parentPath, node.path("name").asText());
                if (!rootPath.isEmpty() && !path.startsWith(rootPath + "/")) {
                    continue;
                }
                if (path.split("/").length > maxDepth) {
                    continue;
                }
                if (categories.size() >= maxNodes) {
                    return new Result(categories, path.split("/").length);
                }
                categories.add(new CategoryItem(
                        node.path("id").asText(), path, node.path("parentId").asText(null)));
            }
            skip += api.settings().limits().pageSize();
        } while (AlfrescoApi.hasMore(page));
        return new Result(categories, null);
    }

    /**
     * The path of a category ({@code HR/Personnel}): with the Categories API by walking up the parents, else
     * from the node path. An unknown id gives an empty path.
     */
    static String pathOf(AlfrescoApi api, String categoryId) {
        if (usesApi(api)) {
            List<String> names = new ArrayList<>();
            String id = categoryId;
            for (int depth = 0; depth < MAX_PATH_DEPTH && !"-root-".equals(id); depth++) {
                var result = api.getRaw(AlfrescoApi.API + "/categories/" + id, Map.of());
                if (!result.isSuccess()) {
                    return "";
                }
                JsonNode entry = AlfrescoApi.MAPPER.readTree(result.body()).path("entry");
                names.addFirst(entry.path("name").asText());
                id = entry.path("parentId").asText("-root-");
            }
            return String.join("/", names);
        }
        var result = api.getRaw(AlfrescoApi.API + "/nodes/" + categoryId, Map.of("include", "path"));
        if (!result.isSuccess()) {
            return "";
        }
        JsonNode entry = AlfrescoApi.MAPPER.readTree(result.body()).path("entry");
        return categoryPath(
                entry.path("path").path("name").asText(), entry.path("name").asText());
    }

    /** {@code /categories/General/HR} plus {@code Personnel} gives {@code HR/Personnel}. */
    static String categoryPath(String parentPath, String name) {
        String[] parts = parentPath.split("/");
        List<String> kept = new ArrayList<>();
        for (int i = 3; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                kept.add(parts[i]);
            }
        }
        kept.add(name);
        return String.join("/", kept);
    }
}
