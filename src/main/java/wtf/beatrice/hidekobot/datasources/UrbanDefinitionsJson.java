package wtf.beatrice.hidekobot.datasources;

import org.json.JSONArray;
import org.json.JSONObject;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.util.ArrayList;
import java.util.List;

final class UrbanDefinitionsJson
{
    private UrbanDefinitionsJson() { }

    static String encode(List<UrbanDefinition> definitions)
    {
        JSONArray json = new JSONArray();
        for (UrbanDefinition entry : definitions)
            json.put(new JSONObject().put("meaning", entry.meaning()).put("example", entry.example())
                    .put("author", entry.author()).put("date", entry.date()));
        return json.toString();
    }

    static List<UrbanDefinition> decode(String data)
    {
        JSONArray json = new JSONArray(data);
        ArrayList<UrbanDefinition> entries = new ArrayList<>(json.length());
        for (int i = 0; i < json.length(); i++)
        {
            JSONObject entry = json.getJSONObject(i);
            entries.add(new UrbanDefinition(entry.getString("meaning"), entry.getString("example"),
                    entry.getString("author"), entry.getString("date")));
        }
        return List.copyOf(entries);
    }
}
