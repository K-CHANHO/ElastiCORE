package ddd;

import com.sun.net.httpserver.HttpServer;
import io.elasticore.sample.ddd.shop.application.port.out.PlaceholderPort;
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

/**
 * An HTTP port whose address is only in configuration (issue 516), generated
 * from blueprint/shop/port/http_address_port.yml and called for real: the
 * port registrar finds the interface, and the call reaches a server in this
 * JVM at the address the configuration gives.
 *
 * The runtime proxy used to hand a ${...} in {@code @url} to the HTTP client
 * as written, so every call of such a port threw.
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
}
