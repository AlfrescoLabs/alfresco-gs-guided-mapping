package dev.guidedmapping.connector.alfresco.seed;

import dev.guidedmapping.connector.alfresco.testing.AlfrescoRest;
import dev.guidedmapping.connector.alfresco.testing.JdkRepositoryHttp;
import java.net.URI;

/** Seeds a running Alfresco for the end-to-end tests: {@code SeedMain <baseUrl> <user> <password>}. */
public final class SeedMain {

    private SeedMain() {}

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: SeedMain <baseUrl> <user> <password>");
            System.exit(2);
        }
        new SeedData(new AlfrescoRest(new JdkRepositoryHttp(URI.create(args[0]), args[1], args[2]))).run();
        System.out.println("Seed data created.");
    }
}
