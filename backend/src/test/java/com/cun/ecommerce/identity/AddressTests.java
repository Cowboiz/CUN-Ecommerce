package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.ApiClient;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

/** ID-16, ID-17 and ID-29 for delivery addresses, over HTTP and with a real PostgreSQL. */
@Tag("database")
class AddressTests extends PasswordResetTestBase {

    private static final String PATH = "/api/v1/me/addresses";
    private static final String UNKNOWN = "0193f0a1-0000-7000-8000-000000000404";

    static Map<String, Object> address(String recipient) {
        var address = new HashMap<String, Object>();
        address.put("recipient", recipient);
        address.put("phone", "0912345678");
        address.put("province", "Thành phố Hồ Chí Minh");
        address.put("ward", "Phường Sài Gòn");
        address.put("street", "1 Lê Lợi");
        return address;
    }

    private static Map<String, Object> asDefault(String recipient) {
        var address = address(recipient);
        address.put("isDefault", true);
        return address;
    }

    @BeforeEach
    void logIn() {
        browser.login(EMAIL, PASSWORD);
        browser.me();
    }

    // One user

    @Test
    void addressIsCreatedReplacedAndDeleted() {
        var created = add(address("An"));

        assertThat(created.status()).isEqualTo(201);
        var id = id(created);
        assertThat(created.headers().getFirst(HttpHeaders.LOCATION)).isEqualTo(PATH + "/" + id);
        var expected = address("An");
        expected.put("id", id);
        expected.put("isDefault", true);
        assertThat(created.json()).isEqualTo(expected);
        assertThat(list().json()).isEqualTo(Map.of("items", List.of(expected)));

        var changed = Map.<String, Object>of(
                "recipient", "Bình",
                "phone", "02838291234",
                "province", "Hà Nội",
                "ward", "Xã Sóc Sơn",
                "street", "Thôn 2",
                "isDefault", true);
        var replaced = put(id, changed);
        expected.putAll(changed);
        assertThat(replaced.status()).isEqualTo(200);
        assertThat(replaced.json()).isEqualTo(expected);
        assertThat(list().json()).isEqualTo(Map.of("items", List.of(expected)));

        var deleted = delete(id);
        assertThat(deleted.status()).isEqualTo(204);
        assertThat(deleted.body()).isNull();
        assertThat(list().json()).isEqualTo(Map.of("items", List.of()));
        assertNotFound(delete(id));
        assertNotFound(put(id, address("An")));
    }

    @Test
    void valuesAreStoredInTheirNormalForm() {
        var typed = address("\u00a0 Nguyễn Văn An ");
        typed.put("phone", " +84 912.345.678 ");
        typed.put("street", "\t1 Lê  Lợi\n");

        var stored = add(typed).json();

        assertThat(stored)
                .containsEntry("recipient", "Nguyễn Văn An")
                .containsEntry("phone", "0912345678")
                .containsEntry("street", "1 Lê  Lợi");
        assertThat(sql.queryForObject("SELECT phone FROM address", String.class))
                .isEqualTo("0912345678");
    }

    /** AddressRequestTests has every rule. Here: what a client sees, without its values. */
    @Test
    void wrongValuesAreNamedAndChangeNothing() {
        var id = id(add(address("An")));
        var before = rows();
        var wrong = address("");
        wrong.put("phone", "0812-345-678");
        wrong.remove("ward");

        for (var answer : List.of(add(wrong), put(id, wrong))) {
            assertRefused(answer, 400, "VALIDATION_FAILED");
            assertThat(answer.json())
                    .containsEntry(
                            "errors",
                            List.of(
                                    Map.of("field", "phone", "message", "must be a Vietnamese phone number"),
                                    Map.of(
                                            "field", "recipient",
                                            "message", "must have 1 to 100 characters and no control characters"),
                                    Map.of("field", "ward", "message", "is required")));
            assertHidden(answer.body(), "0812-345-678");
        }
        for (var value : new Object[] {"true", "", 1, List.of()}) {
            var wrongType = address("An");
            wrongType.put("isDefault", value);
            assertRefused(add(wrongType), 400, "MALFORMED_REQUEST");
        }
        assertThat(rows()).isEqualTo(before);
    }

    @Test
    void idThatIsNoUuidIsAWrongValue() {
        for (var id : List.of("1", "x".repeat(300), "%27%20OR%201=1")) {
            var answer = new ApiClient(port)
                    .send(
                            HttpMethod.DELETE,
                            PATH + "/" + id,
                            null,
                            "Cookie",
                            "__Host-CUN_SESSION=" + browser.session(),
                            "X-XSRF-TOKEN",
                            browser.token());
            assertRefused(answer, 400, "VALIDATION_FAILED");
        }
    }

    /** ID-17: which address is the default, and in which order they come. */
    @Test
    void defaultMovesOnlyWhenTheUserSaysSo() {
        var a = id(add(address("A")));
        var b = id(add(address("B")));
        var c = id(add(asDefault("C")));
        assertThat(names()).containsExactly("*C", "B", "A");

        put(a, asDefault("A"));
        assertThat(names()).containsExactly("*A", "C", "B");
        // Full replacement: a missing isDefault is false, and nothing else becomes the default.
        put(a, address("A"));
        assertThat(names()).containsExactly("C", "B", "A");
        // Not the first one, so not the default either.
        var d = id(add(address("D")));
        assertThat(names()).containsExactly("D", "C", "B", "A");

        put(b, asDefault("B"));
        delete(b);
        assertThat(names()).containsExactly("D", "C", "A");
        delete(d);
        delete(c);
        delete(a);
        add(address("E"));
        assertThat(names()).containsExactly("*E");
    }

    @Test
    void addressesOfTheSameMomentHaveAFixedOrder() {
        fill(account, 10);
        owner.update("UPDATE address SET created_at = now(), is_default = false");

        var order = ids(list());

        assertThat(order).isSortedAccordingTo((x, y) -> y.compareTo(x)).hasSize(10);
        assertThat(ids(list())).isEqualTo(order);
    }

    // Somebody else

    /** ID-16. The role makes no difference: an admin has no way to the address of a customer here. */
    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "SELLER", "ADMIN"})
    void addressOfSomebodyElseIsMissing(String role) {
        var id = id(add(address("An")));
        var before = rows();
        var stranger = account("stranger@example.test", HASH);
        if (!role.equals("CUSTOMER")) {
            sql.update("INSERT INTO user_role (user_id, role) VALUES (?, ?)", stranger, role);
        }
        var other = new Browser(port);
        other.login("stranger@example.test", PASSWORD);

        assertThat(send(other, HttpMethod.GET, PATH, null).json()).isEqualTo(Map.of("items", List.of()));
        for (var method : List.of(HttpMethod.PUT, HttpMethod.DELETE)) {
            var body = method == HttpMethod.PUT ? asDefault("Stolen") : null;
            var foreign = send(other, method, PATH + "/" + id, body);
            var unknown = send(other, method, PATH + "/" + UNKNOWN, body);
            assertNotFound(foreign);
            assertNotFound(unknown);
            // Nothing tells the two apart.
            assertThat(withoutIds(foreign, id)).isEqualTo(withoutIds(unknown, UNKNOWN));
        }
        assertThat(rows()).isEqualTo(before);
        // Each has a limit and a default of their own.
        var own = asDefault("Own");
        own.put("userId", account.toString());
        own.put("user_id", account.toString());
        assertThat(send(other, HttpMethod.POST, PATH, own).status()).isEqualTo(201);
        assertThat(names()).containsExactly("*An");
    }

    private static String withoutIds(Answer answer, String id) {
        return answer.status() + answer.body().replace(id, "ID").replace(answer.requestId(), "REQUEST");
    }

    // Limit

    @Test
    void twentyFirstAddressIsRefused() {
        fill(account, 19);
        assertThat(add(address("20")).status()).isEqualTo(201);

        assertRefused(add(address("21")), 409, "ADDRESS_LIMIT_REACHED");
        // Does not take the default away either.
        var before = rows();
        assertRefused(add(asDefault("21")), 409, "ADDRESS_LIMIT_REACHED");
        assertThat(rows()).isEqualTo(before);

        delete(ids(list()).getFirst());
        assertThat(add(address("20")).status()).isEqualTo(201);
    }

    @RepeatedTest(3)
    void tenAtOnceFillOnlyTheLastPlace() throws Exception {
        fill(account, 19);

        var answers = parallel(10, number -> add(copy(), asDefault("N" + number)));

        assertThat(answers)
                .extracting(Answer::status)
                .filteredOn(it -> it == 201)
                .hasSize(1);
        assertThat(answers)
                .extracting(Answer::status)
                .filteredOn(it -> it == 409)
                .hasSize(9);
        assertThat(rows()).hasSize(20);
        assertThat(defaults()).isEqualTo(1);
    }

    @RepeatedTest(3)
    void firstAddressesAtOnceGiveOneDefault() throws Exception {
        var answers = parallel(10, number -> add(copy(), address("N" + number)));

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(defaults()).isEqualTo(1);
    }

    // At the same time

    @RepeatedTest(5)
    void tenDefaultsAtOnceLeaveOne() throws Exception {
        fill(account, 10);
        var ids = ids(list());

        var answers = parallel(10, number -> put(copy(), ids.get(number), asDefault("N" + number)));

        assertThat(answers).extracting(Answer::status).containsOnly(200);
        assertThat(defaults()).isEqualTo(1);
    }

    /** Both wait for the same lock, so their order is fixed. */
    @ParameterizedTest
    @CsvSource({"true, 204, 404", "false, 200, 204"})
    void deleteAndSetDefaultRunOneAfterTheOther(boolean deleteFirst, int first, int second) {
        var a = id(add(address("A")));
        var b = id(add(address("B")));
        Supplier<Answer> delete = () -> send(copy(), HttpMethod.DELETE, PATH + "/" + b, null);
        Supplier<Answer> change = () -> put(copy(), b, asDefault("B2"));

        var answers = whileLocked(List.of(deleteFirst ? delete : change, deleteFirst ? change : delete), () -> {});

        assertThat(answers).extracting(Answer::status).containsExactly(first, second);
        // If the address was gone already, the old default stays: taking it away was undone.
        assertThat(names()).containsExactly(deleteFirst ? "*A" : "A");
        assertThat(ids(list())).containsExactly(a);
    }

    @RepeatedTest(5)
    void everythingAtOnceEndsWithoutADeadlock() throws Exception {
        fill(account, 10);
        var ids = ids(list());

        var answers = parallel(12, number -> switch (number % 4) {
            case 0 -> add(copy(), asDefault("N" + number));
            case 1 -> put(copy(), ids.get(number % 10), asDefault("N" + number));
            case 2 -> send(copy(), HttpMethod.DELETE, PATH + "/" + ids.get(number % 10), null);
            default -> send(copy(), HttpMethod.PATCH, "/api/v1/me", Map.of("displayName", "N" + number));
        });

        assertThat(answers)
                .extracting(Answer::status)
                .allMatch(it -> List.of(200, 201, 204, 404).contains(it));
        assertThat(defaults()).isLessThanOrEqualTo(1);
    }

    /** ID-29: the request has passed its first check and waits; then the session is revoked. */
    @ParameterizedTest
    @CsvSource({
        "POST, security_version = security_version + 1",
        "PUT, security_version = security_version + 1",
        "DELETE, security_version = security_version + 1",
        "POST, status = 'LOCKED'",
        "PUT, status = 'LOCKED'",
        "DELETE, status = 'LOCKED'"
    })
    void revocationStopsAChangeThatIsAlreadyRunning(String method, String revocation) {
        var id = id(add(address("An")));
        var before = rows();
        var path = method.equals("POST") ? PATH : PATH + "/" + id;
        var body = method.equals("DELETE") ? null : asDefault("Late");

        var answers = whileLocked(
                List.of(() -> send(copy(), HttpMethod.valueOf(method), path, body)),
                () -> sql.update("UPDATE user_account SET " + revocation));

        assertRefused(answers.getFirst(), 401, "UNAUTHENTICATED");
        // The browser may have a new session meanwhile.
        assertThat(cookiesOf(answers.getFirst())).isEmpty();
        assertThat(rows()).isEqualTo(before);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
    }

    /** The other order: the change has the lock, so it is complete before the revocation. */
    @Test
    void changeBeforeARevocationSucceeds() {
        var answers = whileLocked(
                List.of(() -> add(copy(), address("An")), () -> {
                    changePassword(HASH);
                    return null;
                }),
                () -> {});

        assertThat(answers.getFirst().status()).isEqualTo(201);
        assertRefused(browser.me(), 401, "UNAUTHENTICATED");
        assertThat(rows()).hasSize(1);
    }

    // Undone

    @Test
    void failureKeepsTheOldDefault() {
        add(address("A"));
        var b = id(add(address("B")));
        var before = rows();

        // Takes the default away first and then finds nothing.
        assertNotFound(put(UNKNOWN, asDefault("X")));
        assertThat(rows()).isEqualTo(before);

        owner.execute("ALTER TABLE address ADD CONSTRAINT refused CHECK (recipient <> 'X') NOT VALID");
        try {
            assertRefused(put(b, asDefault("X")), 500, "INTERNAL_ERROR");
            assertRefused(add(asDefault("X")), 500, "INTERNAL_ERROR");
        } finally {
            owner.execute("ALTER TABLE address DROP CONSTRAINT refused");
        }
        assertThat(rows()).isEqualTo(before);
    }

    // Helpers

    /** The same session in another object, because a browser of the tests is not made for several threads. */
    private Browser copy() {
        var copy = new Browser(port);
        copy.cookies.putAll(browser.cookies);
        return copy;
    }

    private Answer add(Map<String, Object> address) {
        return add(browser, address);
    }

    private static Answer add(Browser browser, Map<String, Object> address) {
        return send(browser, HttpMethod.POST, PATH, address);
    }

    private Answer put(String id, Map<String, Object> address) {
        return put(browser, id, address);
    }

    private static Answer put(Browser browser, String id, Map<String, Object> address) {
        return send(browser, HttpMethod.PUT, PATH + "/" + id, address);
    }

    private Answer delete(String id) {
        return send(browser, HttpMethod.DELETE, PATH + "/" + id, null);
    }

    private Answer list() {
        var answer = browser.send(HttpMethod.GET, PATH, null);
        assertThat(answer.status()).isEqualTo(200);
        return answer;
    }

    private static String id(Answer answer) {
        return (String) answer.json().get("id");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Answer answer) {
        return (List<Map<String, Object>>) answer.json().get("items");
    }

    private static List<String> ids(Answer answer) {
        return items(answer).stream().map(it -> (String) it.get("id")).toList();
    }

    /** In the order of the answer, the default with a star. */
    private List<String> names() {
        return items(list()).stream()
                .map(it -> ((Boolean) it.get("isDefault") ? "*" : "") + it.get("recipient"))
                .toList();
    }

    private void fill(UUID account, int number) {
        assertThat(sql.update("""
                        INSERT INTO address (user_id, recipient, phone, province, ward, street, is_default)
                        SELECT ?, 'N' || number, '0912345678', 'A', 'B', 'C', number = 1
                          FROM generate_series(1, ?) AS number""", account, number)).isEqualTo(number);
    }

    private int defaults() {
        return sql.queryForObject("SELECT count(*) FROM address WHERE is_default", Integer.class);
    }

    private List<Map<String, Object>> rows() {
        return sql.queryForList("SELECT * FROM address ORDER BY id");
    }

    private static void assertNotFound(Answer answer) {
        assertRefused(answer, 404, "NOT_FOUND");
    }
}
