package dev.guidedmapping.connector.api.model;

public record SchemaLimits(
        int maxFolders, int maxFolderDepth, int maxTags, int maxCategoryNodes, int maxCategoryDepth, int pageSize) {

    public static SchemaLimits defaults() {
        return new SchemaLimits(2000, 3, 1000, 1000, 5, 100);
    }
}
