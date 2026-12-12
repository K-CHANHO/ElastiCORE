package io.elasticore.springboot3.http;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import io.elasticore.runtime.port.ExternalService;
import io.elasticore.runtime.port.HttpEndpoint;
import io.elasticore.springboot3.bean.ApplicationContextProvider;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Jackson 2 only (Spring Boot 3): a DSL enum with a json code field is written by a generated CustomSerializer,
 * not by @JsonValue. A form sends it as that serializer writes it, alone and in a list (issue 520).
 */
public class Jackson2CodedEnumFormTest {

    /** As EnumBaseRules writes an enum with a json field for Jackson 2. */
    @JsonSerialize(using = GrantKind.CustomSerializer.class)
    public enum GrantKind {
        AUTH("ac"),
        REFRESH("rt");

        private final String code;

        GrantKind(String code) {
            this.code = code;
        }

        public String getCode() {
            return code;
        }

        public static class CustomSerializer extends JsonSerializer<GrantKind> {
            @Override
            public void serialize(GrantKind value, JsonGenerator gen, SerializerProvider serializers)
                    throws IOException {
                gen.writeString(value.getCode());
            }
        }
    }

    public static class TokenForm {
        private GrantKind kind;
        private List<GrantKind> allowed;

        public GrantKind getKind() {
            return kind;
        }

        public List<GrantKind> getAllowed() {
            return allowed;
        }
    }

    @ExternalService(protocol = "http", id = "shop.FormPort", url = "http://localhost:1")
    public interface FormPort {
        @HttpEndpoint(
                method = "POST",
                url = "/token",
                contentType = "application/x-www-form-urlencoded",
                paramNames = "form")
        String token(TokenForm form);
    }

    /** kind=ac, and allowed=ac&allowed=rt for a list; before, the names: kind=AUTH and allowed=[AUTH, REFRESH]. */
    @Test
    public void anEnumGoesAsItsSerializerWritesIt() throws Exception {
        MockWebServer server = new MockWebServer();
        server.start();
        try {
            new ApplicationContextProvider().setApplicationContext(new StaticApplicationContext());
            MockEnvironment env = new MockEnvironment()
                    .withProperty("shop.FormPort.url", server.url("/").toString());
            FormPort port = HttpServiceProxyFactory.createService(
                    FormPort.class,
                    FormPort.class.getAnnotation(ExternalService.class),
                    new DefaultListableBeanFactory(),
                    env);

            TokenForm one = new TokenForm();
            one.kind = GrantKind.AUTH;
            server.enqueue(new MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("\"ok\""));
            port.token(one);
            assertEquals(
                    "kind=ac", server.takeRequest(5, TimeUnit.SECONDS).getBody().readUtf8());

            TokenForm several = new TokenForm();
            several.allowed = Arrays.asList(GrantKind.AUTH, GrantKind.REFRESH);
            server.enqueue(new MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("\"ok\""));
            port.token(several);
            assertEquals(
                    "allowed=ac&allowed=rt",
                    server.takeRequest(5, TimeUnit.SECONDS).getBody().readUtf8());
        } finally {
            server.shutdown();
        }
    }
}
