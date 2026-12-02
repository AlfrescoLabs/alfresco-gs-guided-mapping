package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import java.util.List;

/** Properties every document has, offered with owner {@code common}. Text properties are tokenised. */
public final class CommonProperties {

    public static final List<PropertyItem> ALL = List.of(
            item("cm:name", "Name", DataType.STRING, "d:text"),
            item("cm:title", "Title", DataType.STRING, "d:mltext"),
            item("cm:description", "Description", DataType.STRING, "d:mltext"),
            item("cm:created", "Created Date", DataType.DATETIME, "d:datetime"),
            item("cm:modified", "Modified Date", DataType.DATETIME, "d:datetime"),
            item("cm:creator", "Creator", DataType.STRING, "d:text"),
            item("cm:author", "Author", DataType.STRING, "d:text"));

    private CommonProperties() {}

    private static PropertyItem item(String qname, String title, DataType type, String repositoryType) {
        return new PropertyItem(qname, title, type, repositoryType, PropertyOwner.common(), "true");
    }

    public static boolean isCommon(String qname) {
        return ALL.stream().anyMatch(item -> item.qname().equals(qname));
    }
}
