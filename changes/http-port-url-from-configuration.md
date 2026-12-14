### Bug Fixes (HTTP port runtime - an address only in configuration)

#### The runtime proxy resolves `${...}` in `@url`, and a call with no address fails naming `{id}.url`
- Why (issue 516): a port whose address differs by environment wants no address in the model - only
  `{domain}.{Port}.url` in the configuration, or `@url("${...}")` naming a property. `HttpServiceProxyFactory` read
  `environment.getProperty(id + ".url", externalService.url())` and passed the annotation's value on as written:
  - `@url("${probe.base-url}")` reached WebClient as a URI template, so every call threw
    `IllegalArgumentException: Map has no value for 'probe.base-url'`;
  - the port guide's own shape, `http://localhost:${server.port}/fake-courier`, threw `InvalidUrlException: Bad
    authority` with `server.port` set;
  - a default, `${probe.missing:http://...}`, threw `Illegal character in scheme name at index 0`;
  - an empty address (`@url("")` and no property) called port 80 of the local host:
    `WebClientRequestException: Connection refused: /[0:0:0:0:0:0:0:1]:80`.

  A Spring HTTP service client (`httpPort: spring`) resolves the same `@url` through its `base-url` property.
- After: `HttpServiceProxyFactory.serverUrl()` decides the address at each call, for both reads of it (the call and
  the unused `invoke_old`); the WebClient path and the multipart (RestTemplate) path take it from there.
  - `{id}.url`, when the property is set, as before. The annotation's placeholders are then not looked at.
  - Otherwise the annotation's `url` through `Environment.resolveRequiredPlaceholders`, so `${name}` and
    `${name:default}` mean what they mean on the Spring client. A placeholder with no value and no default fails the
    call with the Environment's own `IllegalArgumentException`, which names it
    (`Could not resolve placeholder 'probe.base-url' ...`).
  - When that leaves no address - the property is blank, or it is not set and the annotation's `url` is empty or
    resolves to nothing - the call throws `IllegalStateException: shop.NoUrlPort.url is not set` before anything is
    sent. `IllegalStateException` is what a port call already throws for a configuration it cannot run with
    (`JdbcDbmsGateway`: a JPQL port query without JPA) and what the runtime throws for a key that is missing
    (`FieldCrypto`: `elasticore.crypto.key is not set, ...`).
  - The port guide (2.3 "Address settings in detail", 2.7; en and ko) says where the address comes from. On 3.0
    an address kept only in configuration is written `@url("")` in the model, since a port with no `@url` gets no
    `@ExternalService` there; from 3.1 it needs no `@url` (`http-port-without-url.md`).
- Upgrading: a port that reached a server on port 80 of its own host through an empty address now fails; give it
  `{id}.url=http://localhost`. Nothing else that worked changes: an address with `${` in it failed every call.
- Checked: `PortAddressTest`, through the runtime proxy against a local server, on `elasticore-springboot3` (Spring
  Framework 6.2) and `elasticore-springboot4` (7.0):
  - the issue's three ports as `@url("")`, `@url("")` with `@timeout(connect=300, read=500)` and
    `@url("${probe.base-url}")` write them: each reaches the server, the second ends a call the server never answers
    with a `ReadTimeoutException`;
  - the placeholder is read again at the next call, and `{id}.url` wins over it;
  - `http://localhost:${server.port}/fake-courier` with `server.port` set, and
    `${probe.missing:http://localhost:${probe.port}/by-default}`;
  - no address: `shop.NoUrlPort.url is not set`, also for a placeholder that resolves to nothing and for a blank
    property, with no request sent;
  - a placeholder without a value: the Environment's error.

  Six of the nine fail on the code before the change. The three that pass there hold what already worked: a port
  with an empty `url` calls its property, with its timeouts, and the property wins over a placeholder.
  `HttpServiceProxyFactoryTest` stubs `getProperty("testService.url")`, the read the proxy now makes.

  `HttpPortAddressTest` in `elasticore-template-ddd`: `PlaceholderPort` (`@url("${probe.base-url}")`) is in the
  sample's model (`blueprint/shop/port/http_address_port.yml`), generated and compiled with it, registered by
  `PortServiceRegistrar` and called against a server in the test's JVM. The call arrives at the address the
  property gives; before the change it throws `IllegalArgumentException: Map has no value for 'probe.base-url'`.
- Files: `HttpServiceProxyFactory.java`, `PortAddressTest.java`, `HttpServiceProxyFactoryTest.java`,
  `elasticore-template-ddd` (`http_address_port.yml`, `HttpPortAddressTest`), `elasticore-dsl-port-guide.md`
  (en, ko).
