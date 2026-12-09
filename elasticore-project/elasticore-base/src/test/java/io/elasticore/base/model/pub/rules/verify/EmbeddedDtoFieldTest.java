package io.elasticore.base.model.pub.rules.verify;

import io.elasticore.base.extract.ModelExtractor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An {@code @Embedded} value in the DTO an {@code @expose} entity gets (issue 467).
 *
 * The nested DTO of a relation ({@code branch: Branch @ManyToOne}) is the response's: a request sets the
 * relation through the flattened key, {@code branchBranchId}, so the schema documents the nested DTO as
 * READ_ONLY. An embedded value has no key - its nested DTO is the only way a request sends it. The 2.x
 * generator documented it READ_ONLY as well, so Swagger UI left it out of the request body and client
 * generators made it read-only; an entity that inherited the field through {@code @extend} did not get the
 * mark. The rule engine never wrote it. A value whose {@code @dtype} names no DTO the model has (none, a bare
 * {@code @dto} or {@code @dtype}, or a misspelled name) keeps the mark: the 2.x mapper never copies it back into the
 * entity, so a request cannot set it.
 */
public class EmbeddedDtoFieldTest {

    private static final String MODEL = String.join(
            "\n",
            "entity:",
            "  BusinessInfo:",
            "    meta: entity @embeddable @dto",
            "    fields:",
            "      bizNo: string(13)",
            "      bizNm: string(100)",
            "",
            "  Branch:",
            "    meta: entity @expose",
            "    fields:",
            "      branchId: string(10) @id",
            "      branchNm: string(50)",
            "",
            "  Customer:",
            "    meta: entity @expose",
            "    fields:",
            "      custId: string(15) @id @genid",
            "      bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)",
            "      branch: Branch @ManyToOne",
            "",
            "  Plain:",
            "    meta: entity @expose",
            "    fields:",
            "      plainId: string(15) @id",
            "      bizInfo: BusinessInfo @Embedded",
            "",
            "  BareDto:",
            "    meta: entity @expose",
            "    fields:",
            "      bareDtoId: string(15) @id",
            "      bizInfo: BusinessInfo @Embedded @dto",
            "",
            "  BareDtype:",
            "    meta: entity @expose",
            "    fields:",
            "      bareDtypeId: string(15) @id",
            "      bizInfo: BusinessInfo @Embedded @dtype",
            "",
            "  TypoDtype:",
            "    meta: entity @expose",
            "    fields:",
            "      typoDtypeId: string(15) @id",
            "      bizInfo: BusinessInfo @Embedded @dtype(BizInfoDTO)",
            "",
            "  Company:",
            "    meta: entity @expose",
            "    fields:",
            "      companyId: string(15) @id",
            "      bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)",
            "",
            "  Supplier:",
            "    meta: entity @expose @extend(Company)",
            "    fields:",
            "      grade: string(10)",
            "");

    private static final String BIZ_INFO = "private BusinessInfoDTO bizInfo;";

    private static final String READ_ONLY_BIZ_INFO =
            "@Schema(description = \"bizInfo\" , accessMode = Schema.AccessMode.READ_ONLY )";

    private final List<File> projects = new ArrayList<File>();

    @Test
    public void the2xDtoLeavesTheEmbeddedValueWritable() throws Exception {
        File project = project();
        extract(project);

        assertWritableEmbeddedNextToReadOnlyRelation(found(project, "CustomerDTO.java"));
    }

    @Test
    public void theV3DtoLeavesTheEmbeddedValueWritable() throws Exception {
        File project = project();
        assertEquals(0, run(project, "elasticore.rules.v3"));

        assertWritableEmbeddedNextToReadOnlyRelation(found(project, "CustomerDTO.java"));
    }

    /**
     * Without {@code @dtype} the 2.x mapper copies the value into the DTO but not back: toward the entity it looks for
     * a DTO named BusinessInfo, finds none and skips the field. A request could not set it, so it stays READ_ONLY.
     */
    @Test
    public void the2xDtoKeepsAnEmbeddedValueWithoutDtypeReadOnly() throws Exception {
        File project = project();
        extract(project);

        String bizInfo = block(found(project, "PlainDTO.java"), BIZ_INFO);
        assertTrue(bizInfo.contains(READ_ONLY_BIZ_INFO), bizInfo);
    }

    /**
     * A bare @dto or @dtype, or one that names a DTO the model does not have (BizInfoDTO), names no DTO: the mapper
     * finds none and skips the field as above.
     */
    @Test
    public void the2xDtoKeepsAnEmbeddedValueWhoseDtypeNamesNoDtoReadOnly() throws Exception {
        File project = project();
        extract(project);

        for (String name : new String[] {"BareDtoDTO.java", "BareDtypeDTO.java", "TypoDtypeDTO.java"}) {
            String bizInfo = block(found(project, name), BIZ_INFO);
            assertTrue(bizInfo.contains(READ_ONLY_BIZ_INFO), name + ": " + bizInfo);
        }
    }

    /** The entity that declares the field and the one that inherits it document it alike. */
    @Test
    public void the2xDtoOfTheDeclaringEntityMatchesTheInheritingOne() throws Exception {
        File project = project();
        extract(project);

        String company = block(found(project, "CompanyDTO.java"), BIZ_INFO);
        assertFalse(company.contains("accessMode"), company);
        assertEquals(block(found(project, "SupplierDTO.java"), BIZ_INFO), company);
    }

    /**
     * The rule engine's 2.x-compatible output is the 2.x generator's, but for the generation stamp. The template has
     * no embeddable with a DTO (its Address has no @dto), so elcoreRulesCheck and elcoreTreeCheck never see this field.
     * PlainDTO, BareDtoDTO and BareDtypeDTO are not compared: the 2.x-compatible output leaves out an embedded field
     * without a @dtype value (issue 484). Nor is TypoDtypeDTO: that output writes the misspelled type as named.
     */
    @Test
    public void the2xDtosAreTheCompatibleOutput() throws Exception {
        File legacy = project();
        extract(legacy);
        File compatible = project();
        assertEquals(0, run(compatible, "elasticore.rules.v2"));

        for (String name : new String[] {"CustomerDTO.java", "CompanyDTO.java", "SupplierDTO.java"}) {
            assertEquals(unstamped(found(legacy, name)), unstamped(found(compatible, name)), name);
        }
    }

    private static void assertWritableEmbeddedNextToReadOnlyRelation(String dto) {
        String bizInfo = block(dto, BIZ_INFO);
        assertTrue(bizInfo.contains("@Schema(description = \"bizInfo\"  )"), bizInfo);
        assertFalse(bizInfo.contains("accessMode"), bizInfo);

        String branch = block(dto, "private BranchDTO branch;");
        assertTrue(
                branch.contains("@Schema(description = \"branch\" , accessMode = Schema.AccessMode.READ_ONLY )"),
                branch);
        String branchKey = block(dto, "private String branchBranchId;");
        assertFalse(branchKey.contains("accessMode"), branchKey);
    }

    // ------------------------------------------------------------------

    /** A declaration's line with the annotation lines right above it. */
    private static String block(String src, String declaration) {
        String[] lines = src.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].contains(declaration)) continue;
            int start = i;
            while (start > 0 && lines[start - 1].trim().startsWith("@")) start--;
            StringBuilder out = new StringBuilder();
            for (int j = start; j <= i; j++) out.append(lines[j]).append('\n');
            return out.toString();
        }
        throw new AssertionError("no \"" + declaration + "\" in:\n" + src);
    }

    /** The source without its "//ecd:" line, which carries the time it was written. */
    private static String unstamped(String src) {
        return src.replaceAll("(?m)^//ecd:.*\n", "");
    }

    private File project() throws IOException {
        File project = Files.createTempDirectory("elcore-embedded").toFile();
        projects.add(project);
        File dir = new File(project, "src/main/resources/blueprint/crm");
        assertTrue(new File(dir, "model").mkdirs());
        Files.write(
                new File(dir, "env.yml").toPath(),
                String.join(
                                "\n",
                                "elasticore:",
                                "  enable: true",
                                "  config:",
                                "    domainName: crm",
                                "    framework: springboot",
                                "    mode: jpa",
                                "    j2ee: jakarta",
                                "  namespace:",
                                "    entity: io.acme.crm.entity",
                                "    dto: io.acme.crm.dto",
                                "    repository: io.acme.crm.repository",
                                "    service: io.acme.crm.service",
                                "    control: io.acme.crm.controller",
                                "")
                        .getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "model/model.yml").toPath(), MODEL.getBytes(StandardCharsets.UTF_8));
        return project;
    }

    /** The rule engine, in this JVM, writing layered Java in the output named. */
    private static int run(File project, String output) {
        String[] keys = {
            "elasticore.base.path",
            "elasticore.architecture",
            "elasticore.language",
            "elasticore.rules.force",
            "elasticore.rules.v3",
            "elasticore.rules.v2",
            "elasticore.rules.ts"
        };
        String[] saved = new String[keys.length];
        for (int i = 0; i < keys.length; i++) saved[i] = System.getProperty(keys[i]);
        try {
            for (String k : keys) System.clearProperty(k);
            System.setProperty("elasticore.base.path", project.getAbsolutePath());
            System.setProperty("elasticore.architecture", "layered");
            System.setProperty("elasticore.language", "java");
            System.setProperty("elasticore.rules.force", "true");
            System.setProperty(output, "true");
            return RulesGenRunner.run(new String[0]);
        } finally {
            for (int i = 0; i < keys.length; i++) {
                if (saved[i] == null) System.clearProperty(keys[i]);
                else System.setProperty(keys[i], saved[i]);
            }
        }
    }

    /** The 2.x generator, in this JVM: an exception it throws fails the test. */
    private static void extract(File project) throws Exception {
        // The generator writes under the working directory unless told the project: told both ways here.
        String basePath = System.getProperty("elasticore.base.path");
        System.setProperty("elasticore.base.path", project.getAbsolutePath());
        Object[] context = saveContext();
        try {
            new ModelExtractor(new File(project, "src/main/resources/blueprint").getAbsolutePath())
                    .extract(new io.elasticore.base.extract.FileBasedSourceFileAccessFactory(
                            new File(project, "src/main/java").getAbsolutePath()));
        } finally {
            restoreContext(context);
            if (basePath == null) System.clearProperty("elasticore.base.path");
            else System.setProperty("elasticore.base.path", basePath);
        }
    }

    private static final String[] CONTEXT = {"STATIC_DOMAIN_MAP", "context", "tmpCtx"};

    /** The generator's model context is static; a run leaves its domains there for the tests after it. */
    private static Object[] saveContext() throws Exception {
        Object[] saved = new Object[CONTEXT.length];
        for (int i = 0; i < CONTEXT.length; i++) {
            java.lang.reflect.Field f =
                    io.elasticore.base.model.core.BaseECoreModelContext.class.getDeclaredField(CONTEXT[i]);
            f.setAccessible(true);
            Object value = f.get(null);
            saved[i] = value instanceof java.util.Map
                    ? new java.util.HashMap<Object, Object>((java.util.Map<?, ?>) value)
                    : value;
        }
        return saved;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restoreContext(Object[] saved) throws Exception {
        for (int i = 0; i < CONTEXT.length; i++) {
            java.lang.reflect.Field f =
                    io.elasticore.base.model.core.BaseECoreModelContext.class.getDeclaredField(CONTEXT[i]);
            f.setAccessible(true);
            if (saved[i] instanceof java.util.Map) {
                java.util.Map map = (java.util.Map) f.get(null);
                map.clear();
                map.putAll((java.util.Map) saved[i]);
            } else {
                f.set(null, saved[i]);
            }
        }
    }

    private static String found(File project, String fileName) throws IOException {
        List<File> hits = new ArrayList<File>();
        collect(project, fileName, hits);
        assertEquals(1, hits.size(), fileName + " in " + project + ": " + hits);
        return new String(Files.readAllBytes(hits.get(0).toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static void collect(File dir, String fileName, List<File> hits) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collect(f, fileName, hits);
            else if (f.getName().equals(fileName)) hits.add(f);
        }
    }

    @AfterEach
    void clean() throws Exception {
        java.lang.reflect.Field tmp =
                io.elasticore.base.model.core.BaseECoreModelContext.class.getDeclaredField("tmpCtx");
        tmp.setAccessible(true);
        tmp.set(null, null);
        io.elasticore.base.model.pub.rules.ModelCheck.reset();
        for (File project : projects) delete(project);
    }

    private static void delete(File root) throws IOException {
        if (!root.exists()) return;
        Files.walkFileTree(root.toPath(), new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
