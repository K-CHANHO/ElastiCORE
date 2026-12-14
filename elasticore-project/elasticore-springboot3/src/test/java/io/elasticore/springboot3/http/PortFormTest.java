package io.elasticore.springboot3.http;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.annotation.JsonValue;
import io.elasticore.runtime.port.ExternalService;
import io.elasticore.runtime.port.HttpAuthProvider;
import io.elasticore.runtime.port.HttpEndpoint;
import io.elasticore.springboot3.bean.ApplicationContextProvider;
import io.elasticore.springboot3.domain.Money;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the runtime proxy sends as an application/x-www-form-urlencoded body (issue 520): the fields the JSON of
 * the same object holds - a property under its JSON name, an enum as its JSON value, a list as repeated fields; on
 * 3.0 a date or time value as its toString(), as before - and a WRITE_ONLY property with them, since a form is a
 * request. A MultiValueMap and a String are sent as they are.
 */
public class PortFormTest {

    private static final String FORM = "application/x-www-form-urlencoded";

    /** An enum with a json code as the generator writes it for Jackson 3; Jackson 2 reads the annotation too. */
    public enum GrantKind {
        AUTH("ac"),
        REFRESH("rt");

        private final String code;

        GrantKind(String code) {
            this.code = code;
        }

        @JsonValue
        public String jsonValue() {
            return code;
        }
    }

    /**
     * As the generator writes a DTO: @JsonProperty where the model says @json or @writeonly, @JsonFormat on every
     * date (yyyy-MM-dd, or its @format) and datetime (yyyy-MM-dd HH:mm:ss), none on a time, nulls left out.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class TokenForm {
        @JsonProperty("grant_type")
        private String grantType;

        private String code;
        private GrantKind kind;
        private List<String> scopes;

        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate issuedOn;

        @JsonFormat(pattern = "yyyyMMdd")
        private LocalDate expiresOn;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime issuedAt;

        private LocalTime openAt;

        @JsonProperty(value = "client_secret", access = JsonProperty.Access.WRITE_ONLY)
        private String clientSecret;

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String password;

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime secretAt;

        public String getGrantType() {
            return grantType;
        }

        public String getCode() {
            return code;
        }

        public GrantKind getKind() {
            return kind;
        }

        public List<String> getScopes() {
            return scopes;
        }

        public LocalDate getIssuedOn() {
            return issuedOn;
        }

        public LocalDate getExpiresOn() {
            return expiresOn;
        }

        public LocalDateTime getIssuedAt() {
            return issuedAt;
        }

        public LocalTime getOpenAt() {
            return openAt;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public String getPassword() {
            return password;
        }

        public LocalDateTime getSecretAt() {
            return secretAt;
        }
    }

    /** Java time types as a hand-written class holds them: no @JsonFormat. */
    public static class Schedule {
        private LocalDate day;
        private LocalDateTime at;
        private Duration validFor;

        public LocalDate getDay() {
            return day;
        }

        public LocalDateTime getAt() {
            return at;
        }

        public Duration getValidFor() {
            return validFor;
        }
    }

    /** Date and time values as a hand-written class holds them, where their JSON text and their toString() differ. */
    public static class Moments {
        private OffsetDateTime offset;
        private ZonedDateTime zoned;
        private LocalTime time;
        private List<LocalTime> times;
        private Month month;
        private Date date;
        private java.sql.Timestamp stamp;
        private Calendar calendar;

        public OffsetDateTime getOffset() {
            return offset;
        }

        public ZonedDateTime getZoned() {
            return zoned;
        }

        public LocalTime getTime() {
            return time;
        }

        public List<LocalTime> getTimes() {
            return times;
        }

        public Month getMonth() {
            return month;
        }

        public Date getDate() {
            return date;
        }

        public java.sql.Timestamp getStamp() {
            return stamp;
        }

        public Calendar getCalendar() {
            return calendar;
        }
    }

    /** Values whose JSON text is not their Java text: what the JSON puts in quotes, and what it writes raw. */
    public static class Reading {
        private byte[] signature;
        private Double ratio;

        @JsonRawValue
        private String payload;

        @JsonRawValue
        private String label;

        @JsonRawValue
        private String broken;

        public byte[] getSignature() {
            return signature;
        }

        public Double getRatio() {
            return ratio;
        }

        public String getPayload() {
            return payload;
        }

        public String getLabel() {
            return label;
        }

        public String getBroken() {
            return broken;
        }
    }

    /** Nothing but WRITE_ONLY fields, and no annotation on the class: the JSON of it holds no property. */
    public static class Credentials {
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String secret;

        public String getSecret() {
            return secret;
        }
    }

    public static class Account {
        private String tenant;

        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String apiKey;

        public String getTenant() {
            return tenant;
        }

        public String getApiKey() {
            return apiKey;
        }
    }

    /** Fields of a superclass, numbers, a boolean, and a field left null. */
    public static class OrderForm extends Account {
        private Integer count;
        private Boolean urgent;
        private BigDecimal amount;
        private String memo;

        public Integer getCount() {
            return count;
        }

        public Boolean getUrgent() {
            return urgent;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public String getMemo() {
            return memo;
        }
    }

    public static class Address {
        private String city;
        private String street;

        public String getCity() {
            return city;
        }

        public String getStreet() {
            return street;
        }
    }

    /** Amounts as the generator writes a money field: a Money, which the JSON writes as its BigDecimal. */
    public static class Invoice {
        private Money total;
        private Money deposit;
        private BigDecimal rate;
        private InvoiceLine line;

        public Money getTotal() {
            return total;
        }

        public Money getDeposit() {
            return deposit;
        }

        public BigDecimal getRate() {
            return rate;
        }

        public InvoiceLine getLine() {
            return line;
        }
    }

    public static class InvoiceLine {
        private Money price;

        public Money getPrice() {
            return price;
        }
    }

    /** What the JSON of an object holds and its fields do not say: see whatTheJsonHoldsIsWhatIsSent. */
    public static class ShippingForm {
        private List<String> tags;
        private Address address;
        private Map<String, String> labels;
        private Optional<String> carrier;
        private Optional<String> giftNote;

        @JsonIgnore
        private String note;

        private String internal;

        public List<String> getTags() {
            return tags;
        }

        public Address getAddress() {
            return address;
        }

        public Map<String, String> getLabels() {
            return labels;
        }

        public Optional<String> getCarrier() {
            return carrier;
        }

        public Optional<String> getGiftNote() {
            return giftNote;
        }

        public String getNote() {
            return note;
        }

        public String getSummary() {
            return tags.size() + " tags";
        }
    }

    @ExternalService(protocol = "http", id = "shop.FormPort", url = "http://localhost:1")
    public interface FormPort {
        @HttpEndpoint(method = "POST", url = "/token", contentType = FORM, paramNames = "form")
        String token(TokenForm form);

        @HttpEndpoint(method = "POST", url = "/token", contentType = FORM, paramNames = "form")
        String tokenOf(Credentials form);

        @HttpEndpoint(method = "POST", url = "/token", contentType = FORM, paramNames = "form")
        String tokenOf(MultiValueMap<String, String> form);

        @HttpEndpoint(method = "POST", url = "/token", contentType = FORM, paramNames = "form,written")
        String tokenAs(TokenForm form, HttpAuthProvider written);

        @HttpEndpoint(method = "POST", url = "/order", contentType = FORM, paramNames = "form")
        String order(OrderForm form);

        @HttpEndpoint(method = "POST", url = "/ship", contentType = FORM, paramNames = "form")
        String ship(ShippingForm form);

        @HttpEndpoint(method = "POST", url = "/schedule", contentType = FORM, paramNames = "form")
        String schedule(Schedule form);

        @HttpEndpoint(method = "POST", url = "/moments", contentType = FORM, paramNames = "form")
        String moments(Moments form);

        @HttpEndpoint(method = "POST", url = "/reading", contentType = FORM, paramNames = "form")
        String read(Reading form);

        @HttpEndpoint(method = "POST", url = "/invoice", contentType = FORM, paramNames = "form")
        String invoice(Invoice form);
    }

    private MockWebServer server;
    private FormPort port;

    @BeforeEach
    void start() throws IOException {
        server = new MockWebServer();
        server.start();
        new ApplicationContextProvider().setApplicationContext(new StaticApplicationContext());
        MockEnvironment env = new MockEnvironment()
                .withProperty("shop.FormPort.url", server.url("/").toString());
        port = HttpServiceProxyFactory.createService(
                FormPort.class,
                FormPort.class.getAnnotation(ExternalService.class),
                new DefaultListableBeanFactory(),
                env);
        server.enqueue(
                new MockResponse().setHeader("Content-Type", "application/json").setBody("\"ok\""));
    }

    @AfterEach
    void stop() throws IOException {
        server.shutdown();
    }

    /** The body the server received, as it was sent. */
    private String receivedBody() throws InterruptedException {
        RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
        String contentType = request.getHeader("Content-Type");
        assertTrue(contentType != null && contentType.startsWith(FORM), contentType);
        return request.getBody().readUtf8();
    }

    /** The form the server received: each field's values, decoded, in the order they were sent. */
    private MultiValueMap<String, String> received() throws InterruptedException {
        MultiValueMap<String, String> fields = new LinkedMultiValueMap<>();
        for (String pair : receivedBody().split("&")) {
            int equals = pair.indexOf('=');
            fields.add(
                    URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
        }
        return fields;
    }

    private static MultiValueMap<String, String> form(String... namesAndValues) {
        MultiValueMap<String, String> fields = new LinkedMultiValueMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            fields.add(namesAndValues[i], namesAndValues[i + 1]);
        }
        return fields;
    }

    /** grant_type, as the query and the JSON body of the same DTO say; before, grantType. */
    @Test
    public void aFieldGoesUnderItsJsonName() throws Exception {
        TokenForm form = new TokenForm();
        form.grantType = "authorization_code";
        form.code = "x+y&z=1";
        port.token(form);
        assertEquals(form("code", "x+y&z=1", "grant_type", "authorization_code"), received());
    }

    /** kind=ac; before, the enum's name: kind=AUTH. */
    @Test
    public void anEnumGoesAsItsJsonValue() throws Exception {
        TokenForm form = new TokenForm();
        form.kind = GrantKind.AUTH;
        port.token(form);
        assertEquals(form("kind", "ac"), received());
    }

    /** scopes=read&scopes=write, as HttpQuery.of writes a query; before, one value: [read, write]. */
    @Test
    public void aListGoesAsRepeatedFields() throws Exception {
        TokenForm form = new TokenForm();
        form.scopes = Arrays.asList("read", "write");
        port.token(form);
        assertEquals("scopes=read&scopes=write", receivedBody());
    }

    /** A date of a generated DTO goes as it did: the DTO's own format is the ISO one. */
    @Test
    public void aDateGoesAsItsIsoText() throws Exception {
        TokenForm form = new TokenForm();
        form.issuedOn = LocalDate.of(2026, 12, 12);
        port.token(form);
        assertEquals(form("issuedOn", "2026-12-12"), received());
    }

    /**
     * On 3.0 a date of a generated DTO goes as it did, as its toString(): the @JsonFormat the generator gives a
     * datetime, a date's @format and a @writeonly field's are not applied. 3.1 sends the DTO's JSON format.
     */
    @Test
    public void aDateOfAGeneratedDtoGoesAsItDid() throws Exception {
        TokenForm form = new TokenForm();
        form.issuedOn = LocalDate.of(2026, 12, 12);
        form.expiresOn = LocalDate.of(2027, 1, 31);
        form.issuedAt = LocalDateTime.of(2026, 12, 12, 10, 15, 30, 123000000);
        form.openAt = LocalTime.of(9, 30);
        form.secretAt = LocalDateTime.of(2026, 12, 12, 10, 15);
        port.token(form);

        MultiValueMap<String, String> expected = form(
                "issuedOn", "2026-12-12",
                "expiresOn", "2027-01-31",
                "issuedAt", "2026-12-12T10:15:30.123",
                "openAt", "09:30",
                "secretAt", "2026-12-12T10:15");
        assertEquals(expected, received());
    }

    /** A date or time value of a hand-written class goes as its toString() too, as it did. */
    @Test
    public void aDateOrTimeOfAnyKindGoesAsItsToString() throws Exception {
        Moments form = new Moments();
        form.offset = OffsetDateTime.of(2026, 12, 12, 10, 15, 0, 0, ZoneOffset.ofHours(9));
        form.zoned = ZonedDateTime.of(2026, 12, 12, 10, 15, 30, 120000000, ZoneId.of("Asia/Seoul"));
        form.time = LocalTime.of(9, 30, 15, 120000000);
        form.month = Month.DECEMBER;
        form.date = new Date(1797038130000L);
        form.stamp = new java.sql.Timestamp(1797038130000L);
        form.calendar = new GregorianCalendar();
        form.calendar.setTimeInMillis(1797038130000L);
        port.moments(form);

        MultiValueMap<String, String> expected = form(
                "offset", "2026-12-12T10:15+09:00",
                "zoned", "2026-12-12T10:15:30.120+09:00[Asia/Seoul]",
                "time", "09:30:15.120",
                "month", "DECEMBER",
                "date", form.date.toString(),
                "stamp", form.stamp.toString(),
                "calendar", form.calendar.toString());
        assertEquals(expected, received());
    }

    /** A list of times is one field for each element, each as its toString(); before, one field: [09:30, 10:00]. */
    @Test
    public void aListOfTimesGoesAsOneFieldForEachAsItsToString() throws Exception {
        Moments form = new Moments();
        form.times = Arrays.asList(LocalTime.of(9, 30), LocalTime.of(10, 0));
        port.moments(form);
        assertEquals("times=09%3A30&times=10%3A00", receivedBody());
    }

    /** Without a @JsonFormat a LocalDate goes as its ISO text, as it did: not as the array [2026,12,12]. */
    @Test
    public void aLocalDateGoesAsItsIsoText() throws Exception {
        Schedule form = new Schedule();
        form.day = LocalDate.of(2026, 12, 12);
        port.schedule(form);
        assertEquals(form("day", "2026-12-12"), received());
    }

    /** A Duration too, as its toString(), as it did. */
    @Test
    public void aDurationGoesAsItsIsoText() throws Exception {
        Schedule form = new Schedule();
        form.validFor = Duration.ofHours(1);
        port.schedule(form);
        assertEquals(form("validFor", "PT1H"), received());
    }

    /** A LocalDateTime without seconds goes as its toString(), without them, as it did; the JSON would add them. */
    @Test
    public void aLocalDateTimeGoesAsItsToString() throws Exception {
        Schedule form = new Schedule();
        form.at = LocalDateTime.of(2026, 12, 12, 10, 15);
        port.schedule(form);
        assertEquals(form("at", "2026-12-12T10:15"), received());
    }

    /** The JSON writes a byte[] as a string of Base64, and the form sends that string's content; before, [B@... */
    @Test
    public void aByteArrayGoesAsItsBase64Text() throws Exception {
        Reading form = new Reading();
        form.signature = new byte[] {1, 2, 3};
        port.read(form);
        assertEquals(form("signature", "AQID"), received());
    }

    /**
     * What a form sent before and still sends: a NaN, which the JSON writes as the string "NaN", without its
     * quotes, and a @JsonRawValue as the text it holds - JSON that is not a string, or text that only begins with a
     * string and is not JSON.
     */
    @Test
    public void aNaNAndARawValueGoAsTheyDid() throws Exception {
        Reading form = new Reading();
        form.ratio = Double.NaN;
        form.payload = "{\"a\":1}";
        form.broken = "\"a\" x";
        port.read(form);
        assertEquals(form("ratio", "NaN", "payload", "{\"a\":1}", "broken", "\"a\" x"), received());
    }

    /** A @JsonRawValue that holds a JSON string goes as the string's content, unescaped; before, with its quotes. */
    @Test
    public void aRawValueThatIsAJsonStringGoesAsItsContent() throws Exception {
        Reading form = new Reading();
        form.label = "\"q\\\"1\"";
        port.read(form);
        assertEquals(form("label", "q\"1"), received());
    }

    /**
     * The JSON leaves a WRITE_ONLY property out when it writes; a form is a request and sends it, as it did. Its
     * value goes on its own, without the field's @JsonFormat: a datetime keeps the T it had.
     */
    @Test
    public void aWriteOnlyFieldIsStillSent() throws Exception {
        TokenForm form = new TokenForm();
        form.code = "x";
        form.password = "pw";
        form.secretAt = LocalDateTime.of(2026, 12, 12, 10, 15, 30);
        port.token(form);
        assertEquals(form("code", "x", "password", "pw", "secretAt", "2026-12-12T10:15:30"), received());
    }

    /** client_secret; before, clientSecret. */
    @Test
    public void aWriteOnlyFieldGoesUnderItsJsonName() throws Exception {
        TokenForm form = new TokenForm();
        form.clientSecret = "s3cret";
        port.token(form);
        assertEquals(form("client_secret", "s3cret"), received());
    }

    /** An object whose JSON holds no property at all still sends its WRITE_ONLY fields. */
    @Test
    public void aFormOfWriteOnlyFieldsAloneIsSent() throws Exception {
        Credentials form = new Credentials();
        form.secret = "s3cret";
        port.tokenOf(form);
        assertEquals(form("secret", "s3cret"), received());
    }

    /** What a form sent before and still sends: a superclass's fields, numbers and a boolean; a null is left out. */
    @Test
    public void aNumberABooleanAndASuperclassFieldGoAsTheyDid() throws Exception {
        OrderForm form = new OrderForm();
        ((Account) form).tenant = "acme";
        ((Account) form).apiKey = "k-1";
        form.count = 3;
        form.urgent = true;
        form.amount = new BigDecimal("1200.00");
        port.order(form);
        assertEquals(
                form("tenant", "acme", "count", "3", "urgent", "true", "amount", "1200.00", "apiKey", "k-1"),
                received());
    }

    /**
     * A money goes in plain digits, as its toString() wrote it before: 12350 and 1000, not the 1.235E+4 and 1E+3 of
     * the JSON number. A server reads a form as text.
     */
    @Test
    public void aMoneyGoesInPlainDigitsAsItDid() throws Exception {
        Invoice form = new Invoice();
        form.total = Money.of(12345).rounded(-1);
        form.deposit = Money.of(new BigDecimal("1E+3"));
        port.invoice(form);
        assertEquals(form("total", "12350", "deposit", "1000"), received());
    }

    /**
     * Jackson writes no decimal in plain digits whose scale is past 9999 either way. Such a value goes as the JSON
     * writes it, as a JSON body sends it, and does not fail the call.
     */
    @Test
    public void aDecimalTooLongForPlainDigitsGoesAsTheJsonWritesIt() throws Exception {
        Invoice form = new Invoice();
        form.total = Money.of(new BigDecimal("1E+10000"));
        form.rate = new BigDecimal("1E-10000");
        port.invoice(form);
        assertEquals(form("total", "1E+10000", "rate", "1E-10000"), received());
    }

    /** An amount inside an object's JSON text is in plain digits too; before, the object's toString(). */
    @Test
    public void anAmountInsideAnObjectGoesInPlainDigits() throws Exception {
        Invoice form = new Invoice();
        form.line = new InvoiceLine();
        form.line.price = Money.of(new BigDecimal("1E+3"));
        port.invoice(form);
        assertEquals(form("line", "{\"price\":1000}"), received());
    }

    /**
     * Where the JSON of an object and its fields differ, the form follows the JSON: a null in a list is left out, an
     * object or a map inside goes as its JSON text and an Optional as its value or not at all (before, toString()), a
     * getter without a field is sent, and a field the JSON does not write - @JsonIgnore, or no accessor - is not.
     */
    @Test
    public void whatTheJsonHoldsIsWhatIsSent() throws Exception {
        ShippingForm form = new ShippingForm();
        form.tags = Arrays.asList("a", null, "b");
        form.address = new Address();
        form.address.city = "Seoul";
        form.address.street = "1 Main St";
        form.labels = Collections.singletonMap("env", "test");
        form.carrier = Optional.of("express");
        form.giftNote = Optional.empty();
        form.note = "not for the server";
        form.internal = "no accessor";
        port.ship(form);

        MultiValueMap<String, String> expected = form(
                "tags", "a",
                "tags", "b",
                "address", "{\"city\":\"Seoul\",\"street\":\"1 Main St\"}",
                "labels", "{\"env\":\"test\"}",
                "carrier", "express",
                "summary", "3 tags");
        assertEquals(expected, received());
    }

    /** A MultiValueMap parameter is the form: sent as it is. */
    @Test
    public void aMultiValueMapIsSentAsItIs() throws Exception {
        MultiValueMap<String, String> form = form(
                "grant_type", "client_credentials",
                "scope", "read",
                "scope", "write",
                "redirect uri", "https://example.com/cb?a=1&b=x+y");
        port.tokenOf(form);
        assertEquals(form, received());
    }

    /** A String - here what an HttpAuthProvider answers in place of the object - is the body: sent as it is. */
    @Test
    public void aStringIsSentAsItIs() throws Exception {
        String written = "grant_type=password&note=a%2Bb+c";
        port.tokenAs(new TokenForm(), (input, headers) -> written);
        assertEquals(written, receivedBody());
    }
}
