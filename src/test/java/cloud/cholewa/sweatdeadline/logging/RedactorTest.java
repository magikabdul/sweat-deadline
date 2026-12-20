package cloud.cholewa.sweatdeadline.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Addresses below are from the ranges reserved for documentation and tests. */
class RedactorTest {

    private final Redactor redactor = new Redactor(Map.of(
        "DATABASE_HOST", "dbserver.lan",
        "MAIL_HOST", "post",
        "MAIL_RECIPIENT", ""));

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        Database: jdbc:postgresql://db.example.org:5432/sweat-deadline (PostgreSQL 17.6) | Database: jdbc:postgresql://***/sweat-deadline (PostgreSQL 17.6)
        r2dbc:postgresql://192.0.2.10:5432/app?sslMode=require | r2dbc:postgresql://***/app?sslMode=require
        Connection refused: getsockopt: /192.0.2.10:5432 | Connection refused: getsockopt: /***:5432
        Couldn't connect to host, port: smtp.example.org, 587; | Couldn't connect to host, port: smtp.example.org, 587;
        Failed to resolve smtp.example.org:587 | Failed to resolve ***:587
        UnknownHostException: dbserver.lan | UnknownHostException: ***
        cannot reach DBSERVER.LAN now | cannot reach *** now
        550 rejected for <someone.else+x@mail.example.org> | 550 rejected for <***>
        peer 2001:db8::1 closed | peer *** closed
        peer 2001:db8:0:0:0:0:2:1 closed | peer *** closed
        Authorization: Bearer abc.def-123 | Authorization: Bearer ***
        token eyJhbGciOiJSUzI1NiJ9.eyJleHAiOjF9.c2ln done | token *** done
        """)
    void masksPrivateValues(String line, String expected) {
        assertThat(redactor.redact(line)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        Synchronisation 12 (SCHEDULED) finished: OK, 31 challenges, 30 snapshots
        Report for 2026-12-18 sent
        Started SweatDeadlineApplication in 4.512 seconds (process running for 5.001)
        Successfully applied 3 migrations to schema "public", now at version v3 (execution time 00:00.050s)
        at cloud.cholewa.sweatdeadline.challenge.SyncService.execute(SyncService.java:716)
        Netty started on port 8080 (http)
        Starting SweatDeadlineApplication v0.5.0 using Java 21.0.9.1 with PID 1
        Garmin tokens refreshed; access token valid until 2026-12-19T05:00:00Z
        """)
    void leavesOrdinaryLinesAlone(String line) {
        assertThat(redactor.redact(line)).isEqualTo(line);
    }

    @Test
    void passesNothingThrough() {
        assertThat(redactor.redact(null)).isNull();
    }
}
