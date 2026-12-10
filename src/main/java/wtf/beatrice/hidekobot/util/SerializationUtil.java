package wtf.beatrice.hidekobot.util;

import org.apache.commons.lang3.SerializationException;

import java.io.*;
import java.util.Base64;
import java.util.LinkedList;
import java.util.List;

public class SerializationUtil
{

    private SerializationUtil()
    {
        throw new IllegalStateException("Utility class");
    }

    public static String serializeBase64(List<String> dataList)
    {

        try (ByteArrayOutputStream bo = new ByteArrayOutputStream();
             ObjectOutputStream so = new ObjectOutputStream(bo))
        {
            so.writeObject(new LinkedList<>(dataList));
            so.flush();
            return Base64.getEncoder().encodeToString(bo.toByteArray());
        } catch (IOException e)
        {
            throw new SerializationException("Error during serialization", e);
        }
    }

    public static List<String> deserializeBase64(String dataStr)
    {
        byte[] bytes = Base64.getDecoder().decode(dataStr);
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes)))
        {
            input.setObjectInputFilter(ObjectInputFilter.Config.createFilter("maxdepth=3;java.util.LinkedList;!*"));
            if (!(input.readObject() instanceof LinkedList<?> values))
                throw new SerializationException("Expected a list of strings");
            return values.stream().map(String.class::cast).toList();
        } catch (IOException | ClassNotFoundException | ClassCastException e)
        {
            throw new SerializationException("Error during deserialization", e);
        }
    }
}
