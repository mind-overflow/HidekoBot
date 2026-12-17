package wtf.beatrice.hidekobot.datasources;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;
import wtf.beatrice.hidekobot.util.Json;

import java.util.List;

final class UrbanDefinitionsJson
{
    private static final TypeReference<List<UrbanDefinition>> DEFINITIONS = new TypeReference<>() { };

    private UrbanDefinitionsJson() { }

    static String encode(List<UrbanDefinition> definitions)
    {
        try
        {
            return Json.MAPPER.writeValueAsString(definitions);
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalStateException("Could not save definitions", e);
        }
    }

    /** @throws IllegalArgumentException if the saved payload cannot be read */
    static List<UrbanDefinition> decode(String data)
    {
        try
        {
            return Json.MAPPER.readValue(data, DEFINITIONS);
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalArgumentException("Invalid saved definitions", e);
        }
    }
}
