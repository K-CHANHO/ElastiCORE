package io.elasticore.springboot3.http;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import io.elasticore.runtime.port.ExternalService;
import io.elasticore.runtime.port.HttpEndpoint;
import io.elasticore.springboot3.bean.ApplicationContextProvider;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Jackson 2 only (Spring Boot 3): a class-level @JsonNaming names a WRITE_ONLY property of a form as it names the
 * others (issue 520), since a form writes those properties as the JSON writes the rest.
 */
public class Jackson2NamingFormTest {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public static class ClientForm {
        private String clientId;

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String clientSecret;

        public String getClientId() {
            return clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }
    }

    @ExternalService(protocol = "http", id = "shop.FormPort", url = "http://localhost:1")
    public interface FormPort {
        @HttpEndpoint(
                method = "POST",
                url = "/token",
                contentType = "application/x-www-form-urlencoded",
                paramNames = "form")
        String token(ClientForm form);
    }

    /** client_id and client_secret; before, the WRITE_ONLY one went as clientSecret. */
    @Test
    public void aWriteOnlyPropertyIsNamedByTheClassNaming() throws Exception {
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

            ClientForm form = new ClientForm();
            form.clientId = "id-1";
            form.clientSecret = "s3cret";
            server.enqueue(new MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("\"ok\""));
            port.token(form);
            assertEquals(
                    "client_id=id-1&client_secret=s3cret",
                    server.takeRequest(5, TimeUnit.SECONDS).getBody().readUtf8());
        } finally {
            server.shutdown();
        }
    }
}
