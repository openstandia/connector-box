/*
 * Copyright (C) Exclamation Labs 2019. - All Rights Reserved
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 *
 */

package com.exclamationlabs.connid.box;

import com.box.sdk.BoxAPIConnection;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;

import java.util.Arrays;

/**
 * Box API connection for a custom base URL such as a mock server for testing.
 * <p>
 * Compared with the SDK's default connection:
 * <ul>
 * <li>The base URL is used as it is. The Box SDK 4.x appends the API version ("2.0/") to the base URL, but the
 * connector's baseURL configuration is the complete URL of the API like https://api.box.com/2.0/.</li>
 * <li>Cleartext HTTP is allowed. The SDK 4.x accepts only TLS connections, which makes it impossible to use
 * a mock server like http://localhost:8080/.</li>
 * </ul>
 * This connection is used only when a custom base URL is configured.
 */
class BoxCustomBaseURLConnection extends BoxAPIConnection {

    // Set after the super constructor, so it must not be used from modifyHttpClientBuilder().
    private final String apiBaseURL;

    BoxCustomBaseURLConnection(String accessToken, String baseURL) {
        super(accessToken);
        this.apiBaseURL = baseURL.endsWith("/") ? baseURL : baseURL + "/";
    }

    @Override
    public String getBaseURL() {
        return apiBaseURL;
    }

    @Override
    protected OkHttpClient.Builder modifyHttpClientBuilder(OkHttpClient.Builder httpClientBuilder) {
        return httpClientBuilder.connectionSpecs(Arrays.asList(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT));
    }
}
