package dev.guidedmapping.core.testing;

import dev.guidedmapping.connector.api.model.AspectItem;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The schema and a sample that match the seed data of the Alfresco integration tests. */
public final class FixtureSchemas {

    public static final String CONTRACTS = "/Sites/legal/documentLibrary/Contracts";
    public static final String INVOICES = "/Sites/finance/documentLibrary/Invoices";
    public static final String STAFF = "/Sites/hr/documentLibrary/Staff";
    public static final String HR_PERSONNEL_ID = "cat-personnel";

    private FixtureSchemas() {}

    public static RepositorySchema seed() {
        List<LocationItem> locations = List.of(
                new LocationItem("node-contracts", CONTRACTS, "legal / Contracts", 1),
                new LocationItem("node-invoices", INVOICES, "finance / Invoices", 1),
                new LocationItem("node-staff", STAFF, "hr / Staff", 1),
                new LocationItem("node-2024", CONTRACTS + "/2024", "legal / Contracts / 2024", 2),
                new LocationItem("node-q1", CONTRACTS + "/2024/Q1", "legal / Contracts / 2024 / Q1", 3));
        List<TypeItem> types = List.of(
                new TypeItem(
                        "acme:contract",
                        "Contract",
                        "cm:content",
                        List.of("acme:regional"),
                        List.of("acme:contractType", "acme:counterparty", "acme:effectiveDate", "acme:status"),
                        true),
                new TypeItem(
                        "acme:invoice",
                        "Invoice",
                        "cm:content",
                        List.of("acme:regional"),
                        List.of("acme:vendor", "acme:amount", "acme:invoiceDate"),
                        true));
        List<AspectItem> aspects = List.of(new AspectItem("acme:regional", "Regional", List.of("acme:country")));
        List<PropertyItem> properties = new ArrayList<>();
        properties.add(common("cm:name", "Name", DataType.STRING));
        properties.add(common("cm:title", "Title", DataType.STRING));
        properties.add(common("cm:description", "Description", DataType.STRING));
        properties.add(common("cm:created", "Created Date", DataType.DATETIME));
        properties.add(common("cm:modified", "Modified Date", DataType.DATETIME));
        properties.add(common("cm:creator", "Creator", DataType.STRING));
        properties.add(common("cm:author", "Author", DataType.STRING));
        properties.add(owned("acme:contractType", "Contract type", DataType.STRING, "acme:contract", "true"));
        properties.add(owned("acme:counterparty", "Counterparty", DataType.STRING, "acme:contract", "true"));
        properties.add(owned("acme:effectiveDate", "Effective date", DataType.DATE, "acme:contract", "true"));
        properties.add(owned("acme:status", "Status", DataType.STRING, "acme:contract", "true"));
        properties.add(owned("acme:vendor", "Vendor", DataType.STRING, "acme:invoice", "true"));
        properties.add(owned("acme:amount", "Amount", DataType.DECIMAL, "acme:invoice", "true"));
        properties.add(owned("acme:invoiceDate", "Invoice date", DataType.DATE, "acme:invoice", "true"));
        properties.add(new PropertyItem(
                "acme:country",
                "Country",
                DataType.STRING,
                "d:text",
                new PropertyOwner(PropertyOwner.Kind.ASPECT, "acme:regional"),
                "false"));
        List<TagItem> tags = List.of(new TagItem("tag-signed", "signed"), new TagItem("tag-urgent", "urgent"));
        List<CategoryItem> categories = List.of(
                new CategoryItem("cat-hr", "HR", null), new CategoryItem(HR_PERSONNEL_ID, "HR/Personnel", "cat-hr"));
        return new RepositorySchema(locations, types, aspects, properties, tags, categories, List.of(), false);
    }

    private static PropertyItem common(String qname, String title, DataType type) {
        return new PropertyItem(
                qname,
                title,
                type,
                type == DataType.DATETIME ? "d:datetime" : "d:text",
                PropertyOwner.common(),
                "true");
    }

    private static PropertyItem owned(String qname, String title, DataType type, String owner, String tokenised) {
        String repositoryType = switch (type) {
            case DATE -> "d:date";
            case DECIMAL -> "d:double";
            default -> "d:text";
        };
        return new PropertyItem(
                qname, title, type, repositoryType, new PropertyOwner(PropertyOwner.Kind.TYPE, owner), tokenised);
    }

    /** One item per seeded document (30 contracts, 20 invoices, 10 HR documents), each with weight 1. */
    public static Sample seedSample() {
        List<SampleItem> items = new ArrayList<>();
        for (int n = 1; n <= 30; n++) {
            Map<String, Object> props = base(n, "Ana");
            props.put("acme:contractType", "Service");
            props.put("acme:counterparty", "Acme Partner " + n);
            props.put("acme:effectiveDate", "2024-01-" + String.format("%02d", n % 28 + 1));
            props.put("acme:status", "Active");
            props.put("acme:country", n <= 18 ? "ES" : "FR");
            items.add(new SampleItem(
                    "contract-" + n,
                    "contract-" + n + ".txt",
                    CONTRACTS + "/contract-" + n + ".txt",
                    "acme:contract",
                    List.of("acme:regional"),
                    n <= 10 ? List.of("signed") : List.of(),
                    List.of(),
                    props,
                    1));
        }
        for (int n = 1; n <= 20; n++) {
            Map<String, Object> props = base(n, "Ben");
            props.put("acme:vendor", "Vendor " + n);
            props.put("acme:amount", 100.0 * n);
            props.put("acme:invoiceDate", "2024-02-" + String.format("%02d", n));
            props.put("acme:country", "ES");
            items.add(new SampleItem(
                    "invoice-" + n,
                    "invoice-" + n + ".txt",
                    INVOICES + "/invoice-" + n + ".txt",
                    "acme:invoice",
                    List.of("acme:regional"),
                    n <= 5 ? List.of("urgent") : List.of(),
                    List.of(),
                    props,
                    1));
        }
        for (int n = 1; n <= 10; n++) {
            items.add(new SampleItem(
                    "staff-" + n,
                    "staff-" + n + ".txt",
                    STAFF + "/staff-" + n + ".txt",
                    "cm:content",
                    List.of(),
                    List.of(),
                    List.of(HR_PERSONNEL_ID),
                    base(n, "Cara"),
                    1));
        }
        return new Sample("sample-seed", 60, Sample.Method.DBID, items, false);
    }

    private static Map<String, Object> base(int n, String author) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("cm:name", "document-" + n);
        props.put("cm:created", "2024-03-01T10:00:00.000+0000");
        props.put("cm:modified", "2024-03-02T10:00:00.000+0000");
        props.put("cm:creator", "admin");
        props.put("cm:author", author);
        return props;
    }
}
