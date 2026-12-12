package ddd

import com.sun.net.httpserver.HttpServer
import io.elasticore.blueprint.domain.integration.port.PlaceholderPort
import io.elasticore.runtime.port.ExternalService
import io.elasticore.springboot3.bean.PortServiceRegistrar
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.core.env.MapPropertySource
import org.springframework.core.type.AnnotationMetadata
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * An HTTP port whose address is only in configuration (issue 516), generated
 * in Kotlin from blueprint/integration/port/http_address_port.yml and called
 * for real: the port registrar finds the interface, and the call reaches a
 * server in this JVM at the address the configuration gives.
 *
 * The Kotlin interface of a port with a placeholder in `@url` used to hold it
 * unescaped - a string template to Kotlin - and did not compile.
 */
class HttpPortAddressTest {

    /** The registrar, looking where the integration domain's ports are generated. */
    class IntegrationPorts : PortServiceRegistrar() {
        override fun packagesToScan(metadata: AnnotationMetadata): Set<String> =
            setOf(PlaceholderPort::class.java.packageName)
    }

    @Configuration(proxyBeanMethods = false)
    @Import(IntegrationPorts::class)
    class App

    private val requests = CopyOnWriteArrayList<String>()
    private lateinit var server: HttpServer
    private lateinit var base: String
    private var context: AnnotationConfigApplicationContext? = null

    @BeforeEach
    fun startTheOtherSystem() {
        val loopback = InetAddress.getLoopbackAddress()
        server = HttpServer.create(InetSocketAddress(loopback, 0), 0)
        server.createContext("/") { exchange ->
            requests.add("${exchange.requestMethod} ${exchange.requestURI}")
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.start()
        base = "http://${loopback.hostAddress}:${server.address.port}"
    }

    @AfterEach
    fun stop() {
        context?.close()
        server.stop(0)
    }

    private fun startWith(properties: Map<String, Any>): AnnotationConfigApplicationContext {
        val started = AnnotationConfigApplicationContext()
        context = started
        started.environment.propertySources.addFirst(MapPropertySource("ports", properties))
        started.register(App::class.java)
        started.refresh()
        return started
    }

    /** `@url("${probe.base-url}")`: the property is the address. */
    @Test
    fun `a placeholder in the url is the address its property gives`() {
        val ports = startWith(mapOf("probe.base-url" to "$base/placeholder"))

        ports.getBean(PlaceholderPort::class.java).ping()

        assertEquals(listOf("GET /placeholder/ping"), requests)
    }

    /** The compiled interface holds the placeholder as the model wrote it, for the runtime to resolve. */
    @Test
    fun `the interface carries the placeholder as the model wrote it`() {
        val declared = PlaceholderPort::class.java.getAnnotation(ExternalService::class.java)

        assertEquals("\${probe.base-url}", declared.url)
    }
}
