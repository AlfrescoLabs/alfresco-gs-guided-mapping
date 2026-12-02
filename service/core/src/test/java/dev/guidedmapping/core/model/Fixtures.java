package dev.guidedmapping.core.model;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON helpers for schema tests. Single quotes in the text are turned into double quotes. */
final class Fixtures {

    static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Fixtures() {}

    static JsonNode json(String text) {
        return MAPPER.readTree(text.replace('\'', '"'));
    }

    static String mapping(String source, String extraRows, String acceptedFlags) {
        return "{'id':'m-1','targetContentType':'Contract','source':" + source
                + ",'properties':[{'sourceProperty':'acme:contract','targetProperty':'contentType','dataType':'string','generated':true}"
                + extraRows + "],'acceptedFlags':[" + acceptedFlags + "]}";
    }

    static String file(String mapping) {
        return "{'formatVersion':1,'mappings':[" + mapping + "]}";
    }

    static final String LOCATION =
            "{'signal':'location','type':'folder','path':'/Sites/legal/documentLibrary/Contracts','includeSubfolders':true}";
}
