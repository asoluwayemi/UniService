package com.uniservice.bulkmessages;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import com.uniservice.bulkmessages.sms.HttpSmsSender;
import com.uniservice.bulkmessages.sms.SmsProperties;
import com.uniservice.bulkmessages.sms.SmsSendException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The generic HTTP gateway against a tiny local server; checks the key is sent but never logged or reported. */
class HttpSmsSenderTest {

    private static final String KEY = "sk_live_TOPSECRET_12345";

    private HttpServer server;
    private final AtomicReference<String> authHeader = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String reply = "{\"ok\":true}";
    private ListAppender<ILoggingEvent> logs;
    private Logger logger;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/send", exchange -> {
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        logger = (Logger) LoggerFactory.getLogger(HttpSmsSender.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void stop() {
        logger.detachAppender(logs);
        server.stop(0);
    }

    private SmsProperties props() {
        SmsProperties p = new SmsProperties();
        p.setProvider("http");
        p.setUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/send");
        p.setApiKey(KEY);
        p.setSenderId("UNIHR");
        return p;
    }

    @Test
    void postsTheMessageAsJsonWithTheKeyInTheHeader() {
        new HttpSmsSender(props()).send("+2348031234567", "Hello Ada");
        assertThat(authHeader.get()).isEqualTo("Bearer " + KEY);
        assertThat(body.get()).isEqualTo("{\"to\":\"+2348031234567\",\"from\":\"UNIHR\",\"message\":\"Hello Ada\"}");
    }

    @Test
    void aRefusalGivesTheReasonWithoutTheKeyEvenWhenTheProviderEchoesIt() {
        status = 401;
        reply = "{\"error\":\"invalid key " + KEY + "\"}";
        assertThatThrownBy(() -> new HttpSmsSender(props()).send("08031234567", "Hello"))
                .isInstanceOf(SmsSendException.class)
                .hasMessageContaining("401")
                .hasMessageContaining("invalid key ***")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(KEY));
        assertThat(logs.list).isNotEmpty();
        logs.list.forEach(e -> assertThat(e.getFormattedMessage()).doesNotContain(KEY).doesNotContain("08031234567"));
    }

    @Test
    void anUnreachableProviderIsReportedWithoutTheKey() {
        SmsProperties p = props();
        p.setUrl("http://127.0.0.1:1/send?key=" + KEY);
        p.setTimeoutSeconds(2);
        assertThatThrownBy(() -> new HttpSmsSender(p).send("08031234567", "Hello"))
                .isInstanceOf(SmsSendException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(KEY));
        logs.list.forEach(e -> assertThat(e.getFormattedMessage()).doesNotContain(KEY));
    }

    @Test
    void theSettingsNeverPrintTheKey() {
        assertThat(props().toString()).doesNotContain(KEY).contains("(set)");
    }
}
