package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.model.DataType;

/** Alfresco data types to tool data types. Unknown types are strings. */
final class DataTypes {

    private DataTypes() {}

    static DataType of(String alfrescoType) {
        return switch (alfrescoType == null ? "" : alfrescoType) {
            case "d:int", "d:long" -> DataType.INTEGER;
            case "d:float", "d:double" -> DataType.DECIMAL;
            case "d:boolean" -> DataType.BOOLEAN;
            case "d:date" -> DataType.DATE;
            case "d:datetime" -> DataType.DATETIME;
            default -> DataType.STRING;
        };
    }
}
