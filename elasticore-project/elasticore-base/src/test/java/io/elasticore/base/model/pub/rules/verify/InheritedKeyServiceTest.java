package io.elasticore.base.model.pub.rules.verify;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Point 4 of issue 475 in the 3.0 code: an exposed child without a key of its own - an @extend child of an entity with
 * a key, or a @rollup child of its target - has its repository, service and controller by the key it inherits, as 2.x
 * writes them. The 3.0 code wrote none, and said nothing. MyBatis and MongoDB still serve none, and say so.
 */
public class InheritedKeyServiceTest {

    private static final String COMPANY = lines(
            "entity:",
            "  Company:",
            "    meta: entity @expose @jpa:Inheritance(strategy = InheritanceType.JOINED)",
            "    fields:",
            "      companyId: string(15) @id",
            "      name: string(50) @search(like)",
            "  Supplier:",
            "    meta: entity @expose @extend(Company)",
            "    fields:",
            "      grade: string(10) @search(eq)");

    private static final String PAYMENT = lines(
            "entity:",
            "  Payment:",
            "    meta: entity @expose @discriminator(name=ptype, type=STRING)",
            "    fields:",
            "      payId: long @id @sequence",
            "      amount: long",
            "  CardPayment:",
            "    meta: entity @rollup(entity=Payment, type=CARD) @dto @expose(20)",
            "    fields:",
            "      cardNo: string(32)");

    private static final String PAIR = lines(
            "entity:",
            "  Pair:",
            "    meta: entity @expose @jpa:Inheritance(strategy = InheritanceType.JOINED)",
            "    fields:",
            "      leftId: string(10) @id",
            "      rightId: string(10) @id",
            "  PairChild:",
            "    meta: entity @expose @extend(Pair)",
            "    fields:",
            "      note: string(100)",
            "  PairNote:",
            "    meta: entity @repository @extend(Pair)",
            "    fields:",
            "      memo: string(100)");

    /** The key, a version and @deleted in an @abstract parent, which has no table. */
    private static final String STAMPED = lines(
            "entity:",
            "  Stamped:",
            "    meta: entity @abstract",
            "    fields:",
            "      tagId: string(10) @id",
            "      version: long @jpa:Version",
            "      goneAt: timestamp @deleted",
            "  Tag:",
            "    meta: entity @expose @extend(Stamped)",
            "    fields:",
            "      label: string(50)");

    /** The key in an @abstract parent and nothing MyBatis or MongoDB does not write. */
    private static final String PLAIN = lines(
            "entity:",
            "  Keyed:",
            "    meta: entity @abstract",
            "    fields:",
            "      memoId: string(10) @id",
            "  Memo:",
            "    meta: entity @expose @extend(Keyed)",
            "    fields:",
            "      text: string(50)",
            "  Other:",
            "    meta: entity @expose",
            "    fields:",
            "      otherId: string(10) @id");

    /** As PLAIN, with the child @repository alone: no service, no API. */
    private static final String REPOSITORY_ONLY = lines(
            "entity:",
            "  Keyed:",
            "    meta: entity @abstract",
            "    fields:",
            "      memoId: string(10) @id",
            "  Memo:",
            "    meta: entity @repository @extend(Keyed)",
            "    fields:",
            "      text: string(50)",
            "  Other:",
            "    meta: entity @repository",
            "    fields:",
            "      otherId: string(10) @id");

    private static final String TWINS = lines(
            "enumeration:",
            "  CaseStatus:",
            "    meta: enum @db(code) @json(code)",
            "    fields:",
            "      code: string(10) @code",
            "    enum:",
            "      OPEN: OPEN",
            "      DONE: DONE",
            "entity:",
            "  Frame:",
            "    meta: entity @abstract",
            "    fields:",
            "      code: string(15) @id",
            "  Twin:",
            "    meta: entity @expose @owner(ownerId)"
                    + " @access(read=owner, create=user, update=owner, delete=admin, finish=admin)",
            "    fields:",
            "      code: string(15) @id",
            "      ownerId: string(20)",
            "      title: string(50) @search(like)",
            "      status: CaseStatus!",
            "    states:",
            "      status:",
            "        initial: OPEN",
            "        finish: OPEN -> DONE",
            "  Kid:",
            "    meta: entity @expose @extend(Frame) @owner(ownerId)"
                    + " @access(read=owner, create=user, update=owner, delete=admin, finish=admin)",
            "    fields:",
            "      ownerId: string(20)",
            "      title: string(50) @search(like)",
            "      status: CaseStatus!",
            "    states:",
            "      status:",
            "        initial: OPEN",
            "        finish: OPEN -> DONE");

    private static final List<Path> projects = new ArrayList<Path>();

    @AfterAll
    static void cleanUp() throws Exception {
        for (Path project : projects) {
            try (Stream<Path> files = Files.walk(project)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) Files.delete(p);
            }
        }
    }

    @Test
    public void anExtendChildIsServedByItsParentsKey() throws Exception {
        Run java = run(COMPANY, "java", "layered", "jpa", "");
        assertContains(java.file("SupplierRepository.java"), "JpaRepository<Supplier, String>");
        assertContains(java.file("SupplierCoreService.java"), "findById(String companyId)");
        assertContains(java.file("SupplierController.java"), "@GetMapping(\"/{companyId}\")");
        assertContains(java.file("SupplierController.java"), "@PathVariable(\"companyId\") String companyId");
        assertContains(java.file("CrmRepositoryHelper.java"), "SupplierRepository supplier");
        assertTrue(java.has("SupplierService.java"), "the developer's service");

        Run kotlin = run(COMPANY, "kotlin", "layered", "jpa", "");
        assertContains(kotlin.file("SupplierRepository.kt"), "JpaRepository<Supplier, String>");
        assertContains(kotlin.file("SupplierCoreService.kt"), "companyId: String");
        assertContains(kotlin.file("SupplierController.kt"), "@GetMapping(\"/{companyId}\")");
        assertContains(kotlin.file("CrmRepositoryHelper.kt"), "val supplier: SupplierRepository");
    }

    @Test
    public void aRollupChildIsServedByItsTargetsKey() throws Exception {
        Run java = run(PAYMENT, "java", "layered", "jpa", "");
        assertContains(java.file("CardPaymentRepository.java"), "JpaRepository<CardPayment, Long>");
        assertContains(java.file("CardPaymentController.java"), "@GetMapping(\"/{payId}\")");
        // @sequence: create leaves the key to the database, as the parent's does.
        assertContains(java.file("CardPaymentCoreService.java"), "entity.setPayId(null);");

        Run kotlin = run(PAYMENT, "kotlin", "layered", "jpa", "");
        assertContains(kotlin.file("CardPaymentRepository.kt"), "JpaRepository<CardPayment, Long>");
        assertContains(kotlin.file("CardPaymentController.kt"), "@GetMapping(\"/{payId}\")");
        assertContains(kotlin.file("CardPaymentCoreService.kt"), "entity.payId = null");
    }

    /** Issue 509: the class that is written is the parent's PairIdentity. */
    @Test
    public void aChildOfACompositeKeyIsServedByItsParentsKeyClass() throws Exception {
        Run java = run(PAIR, "java", "layered", "jpa", "");
        String repository = java.file("PairChildRepository.java");
        assertContains(repository, "JpaRepository<PairChild, PairIdentity>");
        assertContains(java.file("PairChildCoreService.java"), "new PairIdentity(leftId ,rightId)");
        assertContains(java.file("PairChildController.java"), "@GetMapping(\"/{leftId}/{rightId}\")");
        // @repository alone: the repository and its getter in the helper, no service.
        assertContains(java.file("PairNoteRepository.java"), "JpaRepository<PairNote, PairIdentity>");
        assertFalse(java.has("PairNoteCoreService.java"), "@repository has no service");
        for (String none : new String[] {"PairChildIdentity.java", "PairNoteIdentity.java"}) {
            assertFalse(java.has(none), none);
        }

        Run kotlin = run(PAIR, "kotlin", "layered", "jpa", "");
        assertContains(kotlin.file("PairChildRepository.kt"), "JpaRepository<PairChild, PairIdentity>");
        assertContains(kotlin.file("PairChildCoreService.kt"), "PairIdentity(leftId ,rightId)");
        assertFalse(kotlin.has("PairChildIdentity.kt"), "PairChildIdentity.kt");
    }

    /** An @abstract parent that holds the key and @deleted: a deleted row is not found by the inherited key. */
    @Test
    public void aDeletedRowIsNotFoundByAnInheritedKey() throws Exception {
        Run java = run(STAMPED, "java", "layered", "jpa", "");
        String repository = java.file("TagRepository.java");
        assertContains(repository, "SELECT e FROM Tag e WHERE e.tagId = :id AND e.goneAt IS NULL");
        assertContains(repository, "findById(@Param(\"id\") String id)");
    }

    /** What else is written per served entity reads the same key: the client, the ports, GraphQL, the tests. */
    @Test
    public void theRestOfTheApiHasTheChildToo() throws Exception {
        Run client = run(COMPANY, "ts", "layered", "jpa", "");
        assertContains(client.file("SupplierApi.ts"), "companyId: string");

        Run hexagonal = run(STAMPED, "java", "hexagonal", "jpa", "");
        assertContains(hexagonal.file("TagUseCase.java"), "String tagId");
        assertContains(hexagonal.file("TagRepositoryPort.java"), "Optional<Tag> findById(String tagId);");
        assertContains(hexagonal.file("TagRepositoryAdapter.java"), "return repository.findById(tagId);");

        Run settings = run(
                COMPANY,
                "java",
                "layered",
                "jpa",
                lines("    testCode: contract", "    graphql:", "      enable: true", "    schemaInfo: model"));
        assertContains(
                settings.file("SupplierGraphQlController.java"), "@Argument(\"companyId\") @NotNull String companyId");
        assertContains(settings.file("SupplierContractTest.java"), "companyId");
    }

    /** MyBatis and MongoDB read and write a row by a key of the entity's own: no service, and a warning that says so. */
    @Test
    public void aModeThatCannotServeTheChildSaysSo() throws Exception {
        for (String mode : new String[] {"mybatis", "mongo"}) {
            Run java = run(PLAIN, "java", "layered", mode, "");
            assertContains(
                    java.log,
                    "[Memo] @expose gives it no repository, service or controller over mode: " + mode
                            + ": its key memoId is Keyed's - declare the key in Memo itself, or keep this domain on"
                            + " JPA.");
            assertFalse(java.log.contains("[Other] @expose gives it"), java.log);
            assertFalse(java.has("MemoCoreService.java"), mode + ": MemoCoreService.java");
            assertFalse(java.has("MemoController.java"), mode + ": MemoController.java");
            assertFalse(java.file("CrmRepositoryHelper.java").contains("MemoRepository"), mode);
            assertTrue(java.has("OtherController.java"), mode + ": OtherController.java");
        }
        // The key of a parent with a table of its own: MongoDB says the same, MyBatis refuses the child itself.
        assertContains(
                run(COMPANY, "java", "layered", "mongo", "").log,
                "[Supplier] @expose gives it no repository, service or controller over mode: mongo: its key companyId is"
                        + " Company's");
        Run refused = run(COMPANY, "java", "layered", "mybatis", "");
        assertEquals(1, refused.exit);
        assertContains(refused.log, "Supplier: mode: mybatis does not write extends Company");
        assertFalse(refused.log.contains("[Supplier] @expose gives it"), refused.log);
        // Over JPA it is served, and nothing is said.
        assertFalse(run(PLAIN, "java", "layered", "jpa", "").log.contains("gives it no repository"), "JPA");
        // A child with @repository alone: MongoDB names it too (MyBatis has its own warning for @repository); JPA
        // writes it.
        Run repositoryOnly = run(REPOSITORY_ONLY, "java", "layered", "mongo", "");
        assertContains(
                repositoryOnly.log,
                "[Memo] @repository gives it no repository, service or controller over mode: mongo: its key memoId is"
                        + " Keyed's - declare the key in Memo itself, or keep this domain on JPA.");
        assertFalse(repositoryOnly.log.contains("[Other] @repository gives it"), repositoryOnly.log);
        assertFalse(repositoryOnly.file("CrmRepositoryHelper.java").contains("MemoRepository"), "mongo");
        assertTrue(repositoryOnly.file("CrmRepositoryHelper.java").contains("OtherRepository"), "mongo");
        Run mybatis = run(REPOSITORY_ONLY, "java", "layered", "mybatis", "");
        assertContains(mybatis.log, "[Memo] @repository is not written under mode: mybatis yet");
        assertFalse(mybatis.log.contains("[Memo] @repository gives it"), mybatis.log);
        assertTrue(run(REPOSITORY_ONLY, "java", "layered", "jpa", "")
                .file("CrmRepositoryHelper.java")
                .contains("MemoRepository"));
    }

    /**
     * A child served by the key it inherits gets the access checks of an entity with a key of its own (issue 475,
     * point 4). Twin has its key; Kid has the same fields, the same @access and @owner, and the key of its @abstract
     * parent. What is written to serve them - the CoreService, the service, the controller, the use case, the query
     * port and the adapter - is the same text but for the entity's name, in each language and architecture over JPA.
     */
    @Test
    public void aChildOfAnInheritedKeyChecksAccessAsATwinOfItsOwnKeyDoes() throws Exception {
        String[] checks = {
            "accessAll(\"read\")",
            "accessAll(\"delete\")",
            "accessAll(\"update\")",
            "accessSearch(searchDTO)",
            "ownedOnly(",
            "accessCreate(",
            "accessUpdate(",
            "accessWrite(",
            "\"finish\"",
            "searchCondition(",
            "shown(",
            "shownInList(",
            "create=user, delete=admin, finish=admin, read=owner, update=owner"
        };
        for (String language : new String[] {"java", "kotlin"}) {
            String extension = "java".equals(language) ? ".java" : ".kt";
            for (String architecture : new String[] {"layered", "ddd", "hexagonal"}) {
                String mode = language + " " + architecture;
                Run run = run(TWINS, language, architecture, "jpa", "");
                String twinService = run.file("TwinCoreService" + extension);
                for (String check : checks) assertContains(twinService, check);
                List<String> served = new ArrayList<String>();
                served.add("CoreService");
                served.add("Service");
                served.add("Controller");
                if (!"layered".equals(architecture)) {
                    served.add("QueryPort");
                    served.add("RepositoryAdapter");
                    served.add("RepositoryPort");
                }
                if ("hexagonal".equals(architecture)) served.add("UseCase");
                for (String part : served) {
                    assertEquals(
                            run.file("Twin" + part + extension),
                            run.file("Kid" + part + extension)
                                    .replace("Kid", "Twin")
                                    .replace("kid", "twin"),
                            mode + ": Kid" + part + " is not Twin" + part + " with the name changed");
                }
            }
        }
    }

    // ------------------------------------------------------------------

    /** One generation: its exit code, what it printed and the files it left. */
    private static final class Run {
        final Path project;
        final int exit;
        final String log;

        Run(Path project, int exit, String log) {
            this.project = project;
            this.exit = exit;
            this.log = log;
        }

        boolean has(String fileName) throws IOException {
            return !named(fileName).isEmpty();
        }

        String file(String fileName) throws IOException {
            List<Path> hits = named(fileName);
            assertEquals(1, hits.size(), fileName + ": " + hits + "\n" + log);
            return new String(Files.readAllBytes(hits.get(0)), StandardCharsets.UTF_8);
        }

        private List<Path> named(String fileName) throws IOException {
            try (Stream<Path> files = Files.walk(project)) {
                return files.filter(p -> p.getFileName().toString().equals(fileName))
                        .collect(Collectors.toList());
            }
        }
    }

    private static final String[] KEYS = {
        "elasticore.base.path",
        "elasticore.architecture",
        "elasticore.language",
        "elasticore.rules.force",
        "elasticore.rules.v3",
        "elasticore.rules.v2",
        "elasticore.rules.ts"
    };

    private static Run run(String model, String language, String architecture, String mode, String config)
            throws Exception {
        Path project = Files.createTempDirectory("elcore-inherited-key-service");
        projects.add(project);
        Path domain = project.resolve("src/main/resources/blueprint/crm");
        Files.createDirectories(domain.resolve("model"));
        String env = lines(
                "elasticore:",
                "  enable: true",
                "  config:",
                "    domainName: crm",
                "    framework: springboot",
                "    mode: " + mode,
                "    j2ee: jakarta");
        env += config + lines("  namespace:", "    base: io.acme.crm");
        Files.write(domain.resolve("env.yml"), env.getBytes(StandardCharsets.UTF_8));
        Files.write(domain.resolve("model/model.yml"), model.getBytes(StandardCharsets.UTF_8));

        String[] saved = new String[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) saved[i] = System.getProperty(KEYS[i]);
        PrintStream out = System.out;
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        int exit;
        try {
            for (String key : KEYS) System.clearProperty(key);
            System.setProperty("elasticore.base.path", new File(project.toString()).getAbsolutePath());
            System.setProperty("elasticore.architecture", architecture);
            System.setProperty("elasticore.rules.force", "true");
            if ("ts".equals(language)) {
                System.setProperty("elasticore.rules.ts", "true");
            } else {
                System.setProperty("elasticore.language", language);
                System.setProperty("elasticore.rules.v3", "true");
            }
            System.setOut(new PrintStream(log, true, "UTF-8"));
            exit = RulesGenRunner.run(new String[0]);
        } finally {
            System.setOut(out);
            for (int i = 0; i < KEYS.length; i++) {
                if (saved[i] == null) System.clearProperty(KEYS[i]);
                else System.setProperty(KEYS[i], saved[i]);
            }
        }
        return new Run(project, exit, log.toString("UTF-8"));
    }

    private static void assertContains(String text, String part) {
        assertTrue(text.contains(part), () -> "no \"" + part + "\" in:\n" + text);
    }

    private static String lines(String... lines) {
        return String.join("\n", lines) + "\n";
    }
}
