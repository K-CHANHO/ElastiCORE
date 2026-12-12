package io.elasticore.springboot3.http;

import org.springframework.http.MediaType;
import org.springframework.http.codec.ClientCodecConfigurer;
import org.springframework.http.codec.json.JacksonJsonDecoder;
import org.springframework.http.codec.json.JacksonJsonEncoder;
import org.springframework.http.codec.xml.JacksonXmlDecoder;
import org.springframework.http.codec.xml.JacksonXmlEncoder;
import org.springframework.util.MultiValueMap;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.exc.StreamWriteException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.xml.XmlMapper;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The JSON and XML codecs a port's WebClient reads and writes with, on
 * Jackson 3 (Spring Boot 4). Spring Framework 7 deprecates the Jackson 2
 * codecs for removal; the media types each one accepts are the ones the
 * Jackson 2 version accepts, so a port reads the same responses as before.
 */
final class HttpCodecs {

    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private static final XmlMapper XML = XmlMapper.builder().build();

    /**
     * Writes a form value's JSON text, a decimal in plain digits: a money of 12350 is 12350, not 1.235E+4. The JSON
     * mapper itself, which writes a JSON body, is left as it is.
     */
    private static final ObjectWriter FORM_TEXT = JSON.writer().with(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN);

    private HttpCodecs() {
    }

    /**
     * Adds a form field for each property the JSON of an object holds, under the property's JSON name. The mapper
     * is the one that writes a JSON body: Jackson 3 writes a date as text and an object without a property as an
     * empty one.
     */
    static void addFormFields(MultiValueMap<String, String> form, Object source) {
        for (Map.Entry<String, JsonNode> property : JSON.valueToTree(source).properties()) {
            add(form, property.getKey(), property.getValue());
        }
    }

    /** Adds one form field, its value as the JSON writes it. */
    static void addFormField(MultiValueMap<String, String> form, String name, Object value) {
        add(form, name, JSON.valueToTree(value));
    }

    /**
     * A value goes as its JSON text, and when that JSON text is a string, as the string's content. A list is one
     * field for each element, and null is no field.
     */
    private static void add(MultiValueMap<String, String> form, String name, JsonNode value) {
        if (value.isArray()) {
            for (JsonNode element : value) {
                add(form, name, element);
            }
        } else if (!value.isNull()) {
            form.add(name, value.isString() ? value.stringValue() : content(json(value)));
        }
    }

    /** A value's JSON text, a decimal in plain digits where Jackson writes it so. */
    private static String json(JsonNode value) {
        try {
            return FORM_TEXT.writeValueAsString(value);
        } catch (StreamWriteException notPlain) {
            // Jackson writes no decimal of a scale past 9999 in plain digits; such a value goes as the JSON writes it.
            return value.toString();
        }
    }

    /** The content of a JSON text that is a string, as the parser reads it; any other text as it is. */
    private static String content(String json) {
        try (JsonParser parser = JSON.createParser(json)) {
            if (parser.nextToken() != JsonToken.VALUE_STRING) {
                return json;
            }
            String text = parser.getString();
            return parser.nextToken() == null ? text : json;
        } catch (JacksonException notJson) {
            // Only a @JsonRawValue can hold text that is not JSON. The parser throws on it, and it goes as it is.
            return json;
        }
    }

    static void configure(ClientCodecConfigurer configurer) {
        configurer.defaultCodecs().jacksonJsonDecoder(
                new JacksonJsonDecoder(JSON,
                        MediaType.APPLICATION_JSON,
                        MediaType.TEXT_HTML,
                        new MediaType("text", "html", StandardCharsets.UTF_8),
                        MediaType.TEXT_PLAIN,
                        new MediaType("text", "plain", StandardCharsets.UTF_8)
                ));
        configurer.defaultCodecs().jacksonJsonEncoder(
                new JacksonJsonEncoder(JSON, MediaType.APPLICATION_JSON));
        configurer.defaultCodecs().jacksonXmlDecoder(
                new JacksonXmlDecoder(XML, MediaType.APPLICATION_XML, MediaType.TEXT_XML));
        configurer.defaultCodecs().jacksonXmlEncoder(
                new JacksonXmlEncoder(XML, MediaType.APPLICATION_XML, MediaType.TEXT_XML));
    }
}
