package ddd

import com.sun.net.httpserver.HttpServer
import io.elasticore.blueprint.domain.integration.port.NoUrlPort
import io.elasticore.blueprint.domain.integration.port.PlaceholderPort
import io.elasticore.blueprint.domain.integration.port.TimeoutOnlyPort
import io.elasticore.runtime.port.ExternalService
import io.elasticore.springboot3.bean.PortServiceRegistrar
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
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
 * HTTP ports whose address is only in configuration (issue 516), generated in
 * Kotlin from blueprint/integration/port/http_address_port.yml and called for
 * real: the port registrar finds the three interfaces, and each call reaches a
 * server in this JVM at the address the configuration gives.
 *
 * The Kotlin interface of a port with a placeholder in `@url` used to hold it
 * unescaped - a string template to Kotlin - and did not compile. A port
 * without `@url` used to be generated without the annotation the registrar
 * looks for, so nothing could be given one.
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

    /** No `@url` in the model: the port is a bean all the same, and integration.<Port>.url is its address. */
    @Test
    fun `a port without a url is a bean that calls its property`() {
        val ports = startWith(
            mapOf(
                "integration.NoUrlPort.url" to "$base/no-url",
                "integration.TimeoutOnlyPort.url" to "$base/timeout-only",
            ),
        )

        ports.getBean(NoUrlPort::class.java).ping()
        ports.getBean(TimeoutOnlyPort::class.java).ping()

        assertEquals(listOf("GET /no-url/ping", "GET /timeout-only/ping"), requests)
    }

    /** What the model says beside the address stays with the port. */
    @Test
    fun `a port without a url keeps its timeouts`() {
        val declared = TimeoutOnlyPort::class.java.getAnnotation(ExternalService::class.java)

        assertNotNull(declared, "TimeoutOnlyPort carries no @ExternalService")
        assertEquals("", declared.url)
        assertEquals(300, declared.connectTimeout)
        assertEquals(500, declared.readTimeout)
    }

    @Test
    fun `without its property a call fails naming the key`() {
        val ports = startWith(emptyMap())

        val thrown = assertThrows(IllegalStateException::class.java) { ports.getBean(NoUrlPort::class.java).ping() }

        assertEquals("integration.NoUrlPort.url is not set", thrown.message)
        assertTrue(requests.isEmpty(), requests.toString())
    }
}
