/*
 * Copyright (C) Exclamation Labs 2019. - All Rights Reserved
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 *
 */

package com.exclamationlabs.connid.box;

import com.eclipsesource.json.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.identityconnectors.common.security.GuardedString;
import org.identityconnectors.framework.api.APIConfiguration;
import org.identityconnectors.framework.api.ConnectorFacade;
import org.identityconnectors.framework.api.ConnectorFacadeFactory;
import org.identityconnectors.framework.common.objects.ConnectorObject;
import org.identityconnectors.framework.common.objects.ObjectClass;
import org.identityconnectors.framework.common.objects.OperationOptionsBuilder;
import org.identityconnectors.test.common.TestHelpers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the baseURL configuration using the real {@link BoxConnector} (not LocalBoxConnector)
 * against a local HTTP server which plays the role of the Box API.
 * With a custom base URL, no authentication is done and the client secret is used as the access token.
 */
class BaseURLTests {

    private static final String CLIENT_SECRET = "mock-token";

    private static class RecordedRequest {
        final String method;
        final String path;
        final String authorization;

        RecordedRequest(String method, String path, String authorization) {
            this.method = method;
            this.path = path;
            this.authorization = authorization;
        }
    }

    private HttpServer server;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private ConnectorFacade connector;

    private static void drain(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            drain(exchange.getRequestBody());
            String path = exchange.getRequestURI().getPath();
            requests.add(new RecordedRequest(exchange.getRequestMethod(), path,
                    exchange.getRequestHeaders().getFirst("Authorization")));

            String response;
            int status = 200;
            if (path.equals("/box/users")) {
                response = "{\"entries\":[{\"type\":\"user\",\"id\":\"11446498\",\"name\":\"Aaron Levie\"," +
                        "\"login\":\"ceo@example.com\",\"status\":\"active\"}],\"limit\":1000,\"offset\":0,\"total_count\":1}";
            } else {
                status = 404;
                response = "{\"type\":\"error\",\"status\":404,\"code\":\"not_found\",\"message\":\"Not found\"}";
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();

        String configJson = new JsonObject()
                .add("boxAppSettings", new JsonObject()
                        .add("clientID", "client-id")
                        .add("clientSecret", CLIENT_SECRET)
                        .add("appAuth", new JsonObject()
                                .add("publicKeyID", "public-key-id")
                                .add("privateKey", "dummy")
                                .add("passphrase", "dummy")))
                .add("enterpriseID", "123456789")
                .toString();

        BoxConfiguration config = new BoxConfiguration();
        config.setConfigJson(new GuardedString(configJson.toCharArray()));
        config.setBaseURL("http://127.0.0.1:" + server.getAddress().getPort() + "/box/");

        APIConfiguration impl = TestHelpers.createTestConfiguration(BoxConnector.class, config);
        impl.getResultsHandlerConfiguration().setEnableAttributesToGetSearchResultsHandler(false);
        impl.getResultsHandlerConfiguration().setEnableNormalizingResultsHandler(false);
        impl.getResultsHandlerConfiguration().setEnableFilteredResultsHandler(false);
        impl.setInstanceName("base-url-tests");
        connector = ConnectorFacadeFactory.getInstance().newInstance(impl);
    }

    @AfterEach
    void close() {
        connector.dispose();
        server.stop(0);
    }

    @Test
    void test_doesNotAuthenticate() {
        // When
        connector.test();

        // Then: no token request is sent
        assertTrue(requests.stream().noneMatch(r -> r.path.contains("oauth2")), "no authentication is expected");
    }

    @Test
    void search_sendsApiRequestsToBaseURLWithClientSecretAsToken() {
        // Given
        List<ConnectorObject> results = new ArrayList<>();

        // When
        connector.search(new ObjectClass("user"), null, obj -> {
            results.add(obj);
            return true;
        }, new OperationOptionsBuilder().build());

        // Then
        assertEquals(1, results.size());
        assertEquals("11446498", results.get(0).getUid().getUidValue());

        assertFalse(requests.isEmpty());
        for (RecordedRequest r : requests) {
            assertEquals("/box/users", r.path);
            assertEquals("GET", r.method);
            assertEquals("Bearer " + CLIENT_SECRET, r.authorization);
        }
    }
}
