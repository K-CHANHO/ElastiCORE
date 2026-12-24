package ddd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.elasticore.sample.ddd.board.application.HandoverService;
import io.elasticore.sample.ddd.board.application.dto.HandoverDTO;
import io.elasticore.sample.ddd.board.application.dto.HandoverSrchDTO;
import io.elasticore.sample.ddd.board.domain.model.Party;
import io.elasticore.springboot3.crypto.FieldCrypto;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.tester.AutoConfigureHttpGraphQlTester;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.test.tester.HttpGraphQlTester;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Encrypted fields of a value object, embedded twice (issue 554): Handover.giver and Handover.taker are the same
 * {@code Party} - the second under the prefix {@code @embedded(taker)} - whose phone and e-mail are {@code @encrypt}.
 * The database holds {@code v1:...} in all four columns, whichever way the row is written, and the API the values.
 * Hibernate makes the tables of this sample, so the columns' sizes are those of the entity's mapping, the prefixed
 * ones included. The keys are made for the run (TestCryptoKeys).
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureHttpGraphQlTester
class HandoverEncryptTest {

    private static final String HANDOVERS = "/api/v1/board/handover";

    private static final String[] ENCRYPTED = {"PHONE", "EMAIL", "TAKER_PHONE", "TAKER_EMAIL"};

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private HandoverService handovers;
    @Autowired private HttpGraphQlTester graphql;

    private JsonNode send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        MockHttpServletResponse res = mvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                        .content(body == null ? "" : json.writeValueAsString(body)))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        String text = res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return text.isEmpty() ? null : json.readTree(text);
    }

    private ObjectNode party(String phone, String email, String city) {
        ObjectNode party = json.createObjectNode();
        party.put("phone", phone).put("email", email).put("city", city);
        return party;
    }

    private ObjectNode body(String label, ObjectNode giver, ObjectNode taker) {
        ObjectNode body = json.createObjectNode();
        body.put("label", label);
        if (giver != null) body.set("giver", giver);
        if (taker != null) body.set("taker", taker);
        return body;
    }

    private long create(String label, ObjectNode giver, ObjectNode taker) throws Exception {
        return send(post(HANDOVERS), body(label, giver, taker)).path("handoverId").asLong();
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select * from brd_handover where handover_id = ?", id);
    }

    private String plain(Object stored) {
        return FieldCrypto.current().decrypt((String) stored);
    }

    /** The four columns hold ciphertext of the values, no two the same; the plain ones as they are. */
    private void holds(long id, ObjectNode giver, ObjectNode taker) {
        Map<String, Object> row = row(id);
        Set<Object> seen = new HashSet<Object>();
        for (String column : ENCRYPTED) {
            assertThat((String) row.get(column)).as(column).startsWith("v1:");
            assertThat(seen.add(row.get(column))).as(column + " is the ciphertext of no other column").isTrue();
        }
        assertThat(plain(row.get("PHONE"))).isEqualTo(giver.path("phone").asText());
        assertThat(plain(row.get("EMAIL"))).isEqualTo(giver.path("email").asText());
        assertThat(row.get("CITY")).isEqualTo(giver.path("city").asText());
        assertThat(plain(row.get("TAKER_PHONE"))).isEqualTo(taker.path("phone").asText());
        assertThat(plain(row.get("TAKER_EMAIL"))).isEqualTo(taker.path("email").asText());
        assertThat(row.get("TAKER_CITY")).isEqualTo(taker.path("city").asText());
    }

    private void shows(JsonNode answer, ObjectNode giver, ObjectNode taker) {
        assertThat(answer.path("giver")).as(answer.toString()).isEqualTo(giver);
        assertThat(answer.path("taker")).as(answer.toString()).isEqualTo(taker);
        assertThat(answer.toString()).doesNotContain("v1:").doesNotContain("Bidx");
    }

    private JsonNode read(long id) throws Exception {
        return json.readTree(mvc.perform(get(HANDOVERS + "/" + id)).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("a create with both values: four columns of ciphertext, the plain ones as they are, the API the values")
    void aCreateKeepsBothValuesEncrypted() throws Exception {
        // The same values in both: the stored texts still differ, and so do those of a row made again.
        ObjectNode giver = party("010-1234-5678", "giver@example.com", "Seoul");
        ObjectNode taker = party("010-1234-5678", "giver@example.com", "Busan");
        long id = create("create", giver, taker);
        holds(id, giver, taker);
        shows(read(id), giver, taker);

        long again = create("create again", giver, taker);
        for (String column : ENCRYPTED) assertThat(row(again).get(column)).as(column).isNotEqualTo(row(id).get(column));
        assertThat(row(id).toString()).doesNotContain("1234").doesNotContain("example");
        // Hibernate made the converter when it started: a missing key would have stopped the start.
        assertThat(FieldCrypto.used()).isTrue();
    }

    @Test
    @DisplayName("the columns are as long as the ciphertext - the prefixed ones too, which Hibernate makes from the override")
    void theColumnsHoldTheCiphertextOfTheirLength() {
        // v1: + base64(12 + 4n + 16): 147 for string(20), 575 for string(100); the plain city as declared.
        Map<String, Integer> sizes = jdbc.query(
                "select column_name, character_maximum_length from information_schema.columns"
                        + " where table_name = 'BRD_HANDOVER'",
                rs -> {
                    Map<String, Integer> out = new java.util.HashMap<String, Integer>();
                    while (rs.next()) out.put(rs.getString(1), rs.getInt(2));
                    return out;
                });
        assertThat(sizes).containsEntry("PHONE", 147).containsEntry("EMAIL", 575).containsEntry("CITY", 30);
        assertThat(sizes).containsEntry("TAKER_PHONE", 147).containsEntry("TAKER_EMAIL", 575);
        assertThat(sizes.keySet()).noneMatch(column -> column.endsWith("BIDX"));
    }

    @Test
    @DisplayName("a value that fills its declared length is stored whole in the prefixed column")
    void aValueOfTheFullLengthFitsThePrefixedColumn() throws Exception {
        // 100 characters of three bytes each: its ciphertext is 443 characters, which Hibernate's 255 would refuse.
        String email = "\uAC00".repeat(100);
        ObjectNode giver = party("010-0000-1111", email, "A");
        ObjectNode taker = party("010-0000-2222", email, "B");
        long id = create("full", giver, taker);
        assertThat(email).hasSize(100);
        assertThat(((String) row(id).get("TAKER_EMAIL")).length()).isGreaterThan(255);
        holds(id, giver, taker);
        shows(read(id), giver, taker);
    }

    @Test
    @DisplayName("every other write leaves ciphertext where it wrote, and the API the value")
    void everyWriteKeepsTheColumnsEncrypted() throws Exception {
        ObjectNode giver = party("010-2000-0001", "g1@example.com", "Seoul");
        ObjectNode taker = party("010-2000-0002", "t1@example.com", "Busan");
        long id = create("write", giver, taker);
        Map<String, Object> first = row(id);

        // PUT sends a whole new taker: its columns change, the giver's stay as they were.
        ObjectNode taker2 = party("010-2000-0003", "t2@example.com", "Daegu");
        ObjectNode update = body("write 2", null, taker2);
        update.put("handoverId", id);
        shows(send(put(HANDOVERS), update), giver, taker2);
        holds(id, giver, taker2);
        assertThat(row(id).get("PHONE")).isEqualTo(first.get("PHONE"));
        assertThat(row(id).get("EMAIL")).isEqualTo(first.get("EMAIL"));
        assertThat(row(id).get("TAKER_PHONE")).isNotEqualTo(first.get("TAKER_PHONE"));

        // A PUT that says neither value keeps both.
        Map<String, Object> second = row(id);
        send(put(HANDOVERS), json.createObjectNode().put("handoverId", id).put("label", "write 3"));
        for (String column : ENCRYPTED) assertThat(row(id).get(column)).as(column).isEqualTo(second.get(column));
        shows(read(id), giver, taker2);

        // PUT /batch: each row through update(), both values new.
        ObjectNode giver4 = party("010-2000-0004", "g4@example.com", "Gwangju");
        ObjectNode taker4 = party("010-2000-0005", "t4@example.com", "Incheon");
        ObjectNode batch = body("write 4", giver4, taker4);
        batch.put("handoverId", id);
        send(put(HANDOVERS + "/batch"), json.createArrayNode().add(batch));
        holds(id, giver4, taker4);
        shows(read(id), giver4, taker4);

        // An update by condition: the DTO's values are applied to each row the search finds.
        HandoverDTO change = new HandoverDTO();
        change.setGiver(new Party("010-2000-0006", "g6@example.com", "Ulsan"));
        change.setTaker(new Party("010-2000-0007", "t6@example.com", "Jeju"));
        HandoverSrchDTO where = new HandoverSrchDTO();
        where.setHandoverId(id);
        assertThat(handovers.updateBySpecification(change, where)).isEqualTo(1);
        ObjectNode giver6 = party("010-2000-0006", "g6@example.com", "Ulsan");
        ObjectNode taker6 = party("010-2000-0007", "t6@example.com", "Jeju");
        holds(id, giver6, taker6);
        shows(read(id), giver6, taker6);

        // The command moves the status and writes the row: both values stay what they were.
        Map<String, Object> before = row(id);
        JsonNode done = send(post(HANDOVERS + "/" + id + "/complete"), null);
        assertThat(done.path("status").asText()).isEqualTo("DON");
        shows(done, giver6, taker6);
        for (String column : ENCRYPTED) assertThat(row(id).get(column)).as(column).isEqualTo(before.get(column));
        assertThat(row(id).get("STATUS")).isEqualTo("DON");
        holds(id, giver6, taker6);
    }

    @Test
    @DisplayName("GraphQL writes and answers the same: ciphertext in the columns, the values in the answer")
    void graphQlWritesThemEncryptedToo() throws Exception {
        Long id = graphql.document("mutation { createHandover(input: {label: \"ql\","
                        + " giver: {phone: \"010-3000-0001\", email: \"g@example.com\", city: \"Seoul\"},"
                        + " taker: {phone: \"010-3000-0002\", email: \"t@example.com\", city: \"Busan\"}})"
                        + " { handoverId giver { phone email } taker { phone email } } }")
                .execute()
                .path("createHandover.giver.phone").entity(String.class).isEqualTo("010-3000-0001")
                .path("createHandover.taker.email").entity(String.class).isEqualTo("t@example.com")
                .path("createHandover.handoverId").entity(Long.class).get();
        holds(id, party("010-3000-0001", "g@example.com", "Seoul"), party("010-3000-0002", "t@example.com", "Busan"));

        graphql.document("mutation { updateHandover(input: {handoverId: " + id + ", label: \"ql 2\","
                        + " taker: {phone: \"010-3000-0003\", email: \"u@example.com\", city: \"Daegu\"}})"
                        + " { taker { phone } } }")
                .execute()
                .path("updateHandover.taker.phone").entity(String.class).isEqualTo("010-3000-0003");
        holds(id, party("010-3000-0001", "g@example.com", "Seoul"), party("010-3000-0003", "u@example.com", "Daegu"));

        graphql.document("{ handovers(search: {handoverId: " + id + "}) { content { giver { phone } taker { email } } } }")
                .execute()
                .path("handovers.content[0].giver.phone").entity(String.class).isEqualTo("010-3000-0001")
                .path("handovers.content[0].taker.email").entity(String.class).isEqualTo("u@example.com");
    }

    @Test
    @DisplayName("the search, the list and the export answer the values")
    void theSearchAndTheExportAnswerTheValues() throws Exception {
        ObjectNode giver = party("010-4000-0001", "g@example.com", "Seoul");
        ObjectNode taker = party("010-4000-0002", "t@example.com", "Busan");
        long id = create("exported", giver, taker);
        create("exported other", party("010-4000-0003", "o@example.com", "Daegu"), null);

        JsonNode found = send(post(HANDOVERS + "/search"), json.createObjectNode().put("handoverId", id));
        assertThat(found.path("totalElements").asLong()).isEqualTo(1);
        shows(found.path("content").get(0), giver, taker);

        JsonNode listed = send(post(HANDOVERS + "/search"), json.createObjectNode().put("label", "exported"));
        assertThat(listed.path("content").size()).isEqualTo(2);
        assertThat(listed.toString()).contains("010-4000-0003").doesNotContain("v1:");

        String csv = mvc.perform(post(HANDOVERS + "/export").contentType(MediaType.APPLICATION_JSON)
                        .accept("text/csv").content("{\"search\":{\"handoverId\":" + id + "}}"))
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("010-4000-0001").contains("t@example.com").doesNotContain("v1:");
    }

    /**
     * Neither value can be sorted by an encrypted field, whichever way it is named: the column's order is the
     * ciphertext's, not the value's. The plain city sorts, in both.
     */
    @Test
    @DisplayName("a sort by an encrypted field of the value is refused as an unknown property is")
    void aSortByAnEncryptedFieldOfTheValueIsRefused() throws Exception {
        create("sorted b", party("010-5000-0001", "b@example.com", "Busan"), party("010-5000-0002", "b2@example.com", "Busan"));
        create("sorted a", party("010-5000-0003", "a@example.com", "Ansan"), party("010-5000-0004", "a2@example.com", "Ansan"));

        JsonNode unknown = refusedSort(json.createObjectNode().put("sortCode", "nosuch+"));
        for (String path : new String[] {
            "giver.phone", "giver.email", "taker.phone", "taker.email", "phone", "taker_phone", "giver.phoneBidx"
        }) {
            JsonNode refused = refusedSort(json.createObjectNode().put("sortCode", path + "+"));
            assertThat(refused.path("code").asText()).as(path).isEqualTo(unknown.path("code").asText());
            assertThat(refused.path("detail").asText()).as(path)
                    .isEqualTo(unknown.path("detail").asText().replace("'nosuch'", "'" + path + "'"));
        }
        assertThat(unknown.path("detail").asText()).contains("giver.city").contains("taker.city")
                .doesNotContain("phone").doesNotContain("email");

        // The export sorts through the same search: it refuses them the same.
        String exportOfUnknown = exportSorted("nosuch+");
        for (String path : new String[] {"giver.phone", "taker.email"}) {
            assertThat(exportSorted(path + "+")).as(path).isEqualTo(exportOfUnknown.replace("'nosuch'", "'" + path + "'"));
        }

        for (String sort : new String[] {"giver.city+", "taker.city-"}) {
            JsonNode found = send(post(HANDOVERS + "/search"),
                    json.createObjectNode().put("label", "sorted").put("sortCode", sort));
            assertThat(found.path("content").size()).as(sort).isEqualTo(2);
        }
        JsonNode ordered = send(post(HANDOVERS + "/search"),
                json.createObjectNode().put("label", "sorted").put("sortCode", "giver.city+")).path("content");
        assertThat(ordered.get(0).path("giver").path("city").asText()).isEqualTo("Ansan");
        assertThat(ordered.get(1).path("giver").path("city").asText()).isEqualTo("Busan");
    }

    /** The export of a search sorted so: the refusal's text, which has to be a 400. */
    private String exportSorted(String sortCode) throws Exception {
        MockHttpServletResponse res = mvc.perform(post(HANDOVERS + "/export").contentType(MediaType.APPLICATION_JSON)
                        .accept("text/csv").content("{\"search\":{\"label\":\"sorted\"},\"sortCode\":\"" + sortCode + "\"}"))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as(sortCode + " " + res.getContentAsString()).isEqualTo(400);
        return json.readTree(res.getContentAsString()).path("detail").asText();
    }

    private JsonNode refusedSort(ObjectNode body) throws Exception {
        MockHttpServletResponse res = mvc.perform(post(HANDOVERS + "/search").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andReturn().getResponse();
        assertThat(res.getStatus()).as(body + " " + res.getContentAsString()).isEqualTo(400);
        JsonNode refused = json.readTree(res.getContentAsString());
        assertThat(refused.path("code").asText()).as(res.getContentAsString()).isEqualTo("no-such-property");
        return refused;
    }
}
