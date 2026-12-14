package ddd;

import com.sun.net.httpserver.HttpServer;
import io.elasticore.runtime.port.ExternalService;
import io.elasticore.sample.ddd.shop.application.port.out.NoUrlPort;
import io.elasticore.sample.ddd.shop.application.port.out.PlaceholderPort;
import io.elasticore.sample.ddd.shop.application.port.out.TimeoutOnlyPort;
import io.elasticore.springboot3.bean.PortServiceRegistrar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.type.AnnotationMetadata;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HTTP ports whose address is only in configuration (issue 516), generated
 * from blueprint/shop/port/http_address_port.yml and called for real: the
 * port registrar finds the three interfaces, and each call reaches a server
 * in this JVM at the address the configuration gives.
 *
 * The runtime proxy used to hand a ${...} in {@code @url} to the HTTP client
 * as written, so every call of such a port threw. A port without
 * {@code @url} used to be generated without the annotation the registrar
 * looks for, so nothing could be given one - "No qualifying bean of type
 * NoUrlPort" - and its timeouts went with the annotation.
 */
class HttpPortAddressTest {

    /** The registrar, looking where the shop's outbound ports are generated. */
    static class ShopPorts extends PortServiceRegistrar {
        @Override
        protected Set<String> packagesToScan(AnnotationMetadata metadata) {
            return Set.of(PlaceholderPort.class.getPackageName());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import(ShopPorts.class)
    static class App {}

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private String base;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void startTheOtherSystem() throws IOException {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        base = "http://" + loopback.getHostAddress() + ":" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        if (context != null) context.close();
        server.stop(0);
    }

    private void startWith(Map<String, Object> properties) {
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("ports", properties));
        context.register(App.class);
        context.refresh();
    }

    /** {@code @url("${probe.base-url}")}: the property is the address. */
    @Test
    void aPlaceholderInTheUrlIsTheAddressItsPropertyGives() {
        startWith(Map.of("probe.base-url", base + "/placeholder"));

        context.getBean(PlaceholderPort.class).ping();

        assertEquals(List.of("GET /placeholder/ping"), requests);
    }

    /** No {@code @url} in the model: the port is a bean all the same, and shop.<Port>.url is its address. */
    @Test
    void aPortWithoutAUrlIsABeanThatCallsItsProperty() {
        startWith(Map.of(
                "shop.NoUrlPort.url", base + "/no-url",
                "shop.TimeoutOnlyPort.url", base + "/timeout-only"));

        context.getBean(NoUrlPort.class).ping();
        context.getBean(TimeoutOnlyPort.class).ping();

        assertEquals(List.of("GET /no-url/ping", "GET /timeout-only/ping"), requests);
    }

    /** What the model says beside the address stays with the port. */
    @Test
    void aPortWithoutAUrlKeepsItsTimeouts() {
        ExternalService declared = TimeoutOnlyPort.class.getAnnotation(ExternalService.class);

        assertNotNull(declared, "TimeoutOnlyPort carries no @ExternalService");
        assertEquals("", declared.url());
        assertEquals(300, declared.connectTimeout());
        assertEquals(500, declared.readTimeout());
    }

    @Test
    void withoutItsPropertyACallFailsNamingTheKey() {
        startWith(Map.of());

        IllegalStateException thrown =
                assertThrows(IllegalStateException.class, context.getBean(NoUrlPort.class)::ping);

        assertEquals("shop.NoUrlPort.url is not set", thrown.getMessage());
        assertTrue(requests.isEmpty(), requests.toString());
    }
}
