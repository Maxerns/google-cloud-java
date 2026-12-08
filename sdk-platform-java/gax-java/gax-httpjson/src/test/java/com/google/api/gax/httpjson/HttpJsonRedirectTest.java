/*
 * Copyright 2026 Google LLC
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 *     * Redistributions of source code must retain the above copyright
 * notice, this list of conditions and the following disclaimer.
 *     * Redistributions in binary form must reproduce the above
 * copyright notice, this list of conditions and the following disclaimer
 * in the documentation and/or other materials provided with the
 * distribution.
 *     * Neither the name of Google LLC nor the names of its
 * contributors may be used to endorse or promote products derived from
 * this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.google.api.gax.httpjson;

import static com.google.common.truth.Truth.assertThat;

import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.protobuf.Empty;
import com.google.protobuf.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

class HttpJsonRedirectTest {

  private static final int[] REDIRECT_STATUS_CODES = {301, 302, 303, 307, 308};
  private static final String ENDPOINT = "https://origin.example";
  private static final String REDIRECT_TARGET = "https://target.example/redirected?secret=token";

  private static final class RedirectingTransport extends MockHttpTransport {
    final List<String> requestedUrls = new ArrayList<>();
    private final int statusCode;

    RedirectingTransport(int statusCode) {
      this.statusCode = statusCode;
    }

    @Override
    public LowLevelHttpRequest buildRequest(String method, String url) {
      requestedUrls.add(url);
      return new MockLowLevelHttpRequest(url) {
        @Override
        public LowLevelHttpResponse execute() {
          MockLowLevelHttpResponse response = new MockLowLevelHttpResponse();
          response.setStatusCode(statusCode);
          response.setContentType("application/json");
          response.setContent("{}");
          response.addHeader("Location", REDIRECT_TARGET);
          return response;
        }
      };
    }
  }

  private static HttpRequestRunnable.RunnableResult executeRequest(
      String method, String body, RedirectingTransport transport) {
    HttpRequestFormatter<Field> formatter =
        ProtoMessageRequestFormatter.<Field>newBuilder()
            .setPath("/v1/item", request -> Collections.emptyMap())
            .setQueryParamsExtractor(request -> Collections.emptyMap())
            .setRequestBodyExtractor(request -> body)
            .build();
    HttpResponseParser<Empty> parser =
        ProtoMessageResponseParser.<Empty>newBuilder()
            .setDefaultInstance(Empty.getDefaultInstance())
            .build();
    ApiMethodDescriptor<Field, Empty> descriptor =
        ApiMethodDescriptor.<Field, Empty>newBuilder()
            .setFullMethodName("test.Service.Call")
            .setHttpMethod(method)
            .setRequestFormatter(formatter)
            .setResponseParser(parser)
            .build();
    AtomicReference<HttpRequestRunnable.RunnableResult> resultRef = new AtomicReference<>();
    new HttpRequestRunnable<>(
            Field.newBuilder().setName("a").build(),
            descriptor,
            ENDPOINT,
            HttpJsonCallOptions.newBuilder().build(),
            transport,
            HttpJsonMetadata.newBuilder().build(),
            resultRef::set)
        .run();
    return resultRef.get();
  }

  @TestFactory
  Stream<DynamicTest> run_getDoesNotFollowRedirects() {
    return IntStream.of(REDIRECT_STATUS_CODES)
        .mapToObj(
            statusCode ->
                DynamicTest.dynamicTest(
                    "status " + statusCode,
                    () -> {
                      RedirectingTransport transport = new RedirectingTransport(statusCode);
                      HttpRequestRunnable.RunnableResult result =
                          executeRequest("GET", "", transport);

                      assertThat(result.getStatusCode()).isEqualTo(statusCode);
                      assertThat(transport.requestedUrls).containsExactly(ENDPOINT + "/v1/item");
                      assertThat(result.getTrailers().getException().getMessage())
                          .doesNotContain(REDIRECT_TARGET);
                    }));
  }

  @TestFactory
  Stream<DynamicTest> run_postDoesNotFollowRedirects() {
    return IntStream.of(REDIRECT_STATUS_CODES)
        .mapToObj(
            statusCode ->
                DynamicTest.dynamicTest(
                    "status " + statusCode,
                    () -> {
                      RedirectingTransport transport = new RedirectingTransport(statusCode);
                      HttpRequestRunnable.RunnableResult result =
                          executeRequest("POST", "{\"name\":\"a\"}", transport);

                      assertThat(result.getStatusCode()).isEqualTo(statusCode);
                      assertThat(transport.requestedUrls).containsExactly(ENDPOINT + "/v1/item");
                    }));
  }
}
