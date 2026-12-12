### Bug Fixes (v3 HTTP port - a port without `@url`)

#### The 3.0 code writes `@ExternalService` for an HTTP port without `@url`, so the runtime registers it
- Why (issue 516): a port whose address differs by environment gives none in the model and sets
  `{domain}.{Port}.url` in each. `PortBaseRules.serviceAnnotation` wrote the annotation only for a port with a url,
  as 2.x does, and the port runtime registers only an interface that carries it (`PortServiceRegistrar`):
  - a port with no `@url` had no bean - `No qualifying bean of type '...NoUrlPort' available` where it is injected;
  - its `@auth` and `@timeout` values were dropped with the annotation;
  - under `httpPort: spring`, a port without `@url` that stays on the port runtime (a form post, say) had no bean
    either. The same model's Spring client had one, calling `shop.NoUrlPort.url`.

  `elcoreValidate -Pstrict` and the build said nothing about it.
- After: the 3.0 code, Java and Kotlin, writes the annotation for every HTTP port on the port runtime, with
  `url=""` when the model has no `@url`, and the `authKey` and timeouts as before:
  `@ExternalService(protocol="http", id="shop.TimeoutOnlyPort" ,url="", connectTimeout=300, readTimeout=500)`. The
  runtime registers the port, calls `{id}.url`, and fails a call that has no address with
  `shop.NoUrlPort.url is not set` (`http-port-url-from-configuration.md`).
- Not changed: the 2.x generator and the 2.x-compatible output (`output = 'v2'`), which write no annotation without
  a url, and a port generated as a Spring client. A port with an `@url` is written as it was.
- On `main` only (3.1): the generated interface of an existing 3.0 project changes for its HTTP ports without
  `@url`, and such a port becomes a bean. A bean the application declares for the port itself is still the one
  injected: the registrar drops its own beside it
  (`PortServiceRegistrarTest.aBeanTheApplicationDeclaredIsTheOneUsed`), or keeps it under the port's name when the
  application's is `@Primary`. A bean declared `@ConditionalOnMissingBean` is skipped where the port runtime's
  registration is loaded first, as for any port with `@url`: run by hand, with the class that imports the registrar
  registered before the class declaring the bean, the proxy was injected and the call failed with
  `shop.NoUrlPort.url is not set`; declared in the importing class, in a class registered before it, or beside the
  auto-configuration, the application's bean was injected. The migration guide's "3.0 -> 3.1" says so under
  "Smaller changes"; the port guide's 2.3 no longer asks for `@url("")` in the 3.0 code (en, ko).
- Checked:
  - `HttpPortWithoutUrlTest`, from the issue's model through the generators: the 3.0 Java and the Kotlin interface
    of `NoUrlPort`, `TimeoutOnlyPort`, an `@auth`-only port and `PlaceholderPort` carry the annotation with what
    the model gave; the 2.x-compatible interface of each equals the 2.x generator's under the stamp line, with no
    annotation for the three without a url, and with it for `@url("")` - the form the port guide gives a
    2.x-compatible project; under `httpPort: spring` (Spring Boot 4) `NoUrlPort` is the `@HttpExchange` client it
    was, with `base-url=${shop.NoUrlPort.url:}`, and a form port without `@url` is annotated. The 2.x-compatible
    case passes before the change too; the others fail there.
  - `PortArtifactTest.aPortWithoutAUrl_isAnExternalServiceInThe30Code`: the same on the rule alone.
  - `HttpPortAddressTest` in `elasticore-template-ddd` (Java) and in `elasticore-template-kt` (Kotlin): `NoUrlPort`
    and `TimeoutOnlyPort` join `PlaceholderPort` in each sample's model (`http_address_port.yml`), are generated
    and compiled with it, registered by `PortServiceRegistrar` and called against a server in the test's JVM. Each
    call arrives at the address its property gives, `TimeoutOnlyPort` carries `connectTimeout=300,
    readTimeout=500`, and without its property `NoUrlPort` fails with `... .url is not set`. Before the change
    these three tests fail in both samples: `No qualifying bean of type '...NoUrlPort' available`, and
    `TimeoutOnlyPort carries no @ExternalService`.
  - `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did before.
- Files: `PortBaseRules.java`, `HttpPortWithoutUrlTest.java` (new), `PortArtifactTest.java`,
  `elasticore-template-ddd` and `elasticore-template-kt` (`http_address_port.yml`, `HttpPortAddressTest`),
  `elasticore-dsl-port-guide.md` and `elasticore-migration-guide.md` (en, ko).
