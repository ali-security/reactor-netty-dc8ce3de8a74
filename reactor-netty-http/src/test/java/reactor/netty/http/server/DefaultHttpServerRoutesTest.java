/*
 * Copyright (c) 2021 VMware, Inc. or its affiliates, All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package reactor.netty.http.server;

import io.netty.handler.codec.http.HttpMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import reactor.core.publisher.Mono;
import reactor.netty.NettyOutbound;
import reactor.test.StepVerifier;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link DefaultHttpServerRoutes}
 *
 * @author Sascha Dais
 * @since 1.0.8
 */
class DefaultHttpServerRoutesTest {

	@Test
	void directoryRouteTest() throws URISyntaxException {

		HttpServerRequest request = Mockito.mock(HttpServerRequest.class);

		Mockito.when(request.paramsResolver(Mockito.any())).thenReturn(request);
		Mockito.when(request.uri()).thenReturn("/test");
		Mockito.when(request.method()).thenReturn(HttpMethod.GET);

		Subscription subscription = Mockito.mock(Subscription.class);

		NettyOutbound outbound = Mockito.mock(NettyOutbound.class);
		Mockito.doAnswer(invocation -> {
			Subscriber<Void> subscriber = invocation.getArgument(0);
			subscriber.onSubscribe(subscription);
			subscriber.onNext(null);
			subscriber.onComplete();
			return null;
		}).when(outbound).subscribe(Mockito.any());
		HttpServerResponse response = Mockito.mock(HttpServerResponse.class);

		Mockito.when(response.sendFile(Mockito.any())).thenReturn(outbound);

		Path resource = Paths.get(getClass().getResource("/public").toURI());

		DefaultHttpServerRoutes routes = new DefaultHttpServerRoutes();

		HttpServerRoutes route = routes.directory("/test", resource);
		Publisher<Void> publisher = route.apply(request, response);

		assertThat(publisher).isNotNull();

		StepVerifier.create(publisher)
				.expectNextMatches(p -> true)
				.expectComplete()
				.verify(Duration.ofMillis(200));

	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/test/index.html",
			"/test/./index.html"})
	void directoryRouteServesFilesInsideDirectory(String uri) throws URISyntaxException {
		Path resource = Paths.get(getClass().getResource("/public").toURI());
		Path expected = resource.resolve("index.html").toAbsolutePath().normalize();

		HttpServerRequest request = mockRequest(uri);
		HttpServerResponse response = mockResponse();

		Publisher<Void> publisher =
				new DefaultHttpServerRoutes().directory("/test", resource)
				                             .apply(request, response);

		assertThat(publisher).isNotNull();
		Mockito.verify(response).sendFile(Mockito.argThat(p -> expected.equals(p.toAbsolutePath().normalize())));
		Mockito.verify(response, Mockito.never()).sendNotFound();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/test/..",
			"/test/../smallFile.txt",
			"/test/./../smallFile.txt",
			"/test/../public/../smallFile.txt",
			"/test/%2e%2e/smallFile.txt",
			"/test/%2E%2E/smallFile.txt",
			"/test/..%2fsmallFile.txt",
			"/test/%2e%2e%2fsmallFile.txt"})
	void directoryRouteDoesNotServeFilesOutsideDirectory(String uri) throws URISyntaxException {
		doTestDirectoryRouteDoesNotServeFilesOutsideDirectory(uri);
	}

	@Test
	@DisabledOnOs(OS.WINDOWS)
	void directoryRouteDoesNotServeAbsolutePaths() throws URISyntaxException {
		Path resource = Paths.get(getClass().getResource("/public").toURI());
		Path outside = resource.resolve("../smallFile.txt").toAbsolutePath().normalize();

		// After the route prefix is removed, the remaining path is absolute: "/<path to>/smallFile.txt"
		doTestDirectoryRouteDoesNotServeFilesOutsideDirectory("/test/" + outside.toUri().getRawPath());
	}

	private void doTestDirectoryRouteDoesNotServeFilesOutsideDirectory(String uri) throws URISyntaxException {
		Path resource = Paths.get(getClass().getResource("/public").toURI());
		// The targeted file is readable and located just outside the served directory
		assertThat(Files.isReadable(resource.resolve("../smallFile.txt"))).isTrue();

		HttpServerRequest request = mockRequest(uri);
		HttpServerResponse response = mockResponse();

		Publisher<Void> publisher =
				new DefaultHttpServerRoutes().directory("/test", resource)
				                             .apply(request, response);

		Mockito.verify(response, Mockito.never()).sendFile(Mockito.any());
		Mockito.verify(response).sendNotFound();

		StepVerifier.create(publisher)
		            .expectComplete()
		            .verify(Duration.ofSeconds(5));
	}

	private static HttpServerRequest mockRequest(String uri) {
		HttpServerRequest request = Mockito.mock(HttpServerRequest.class);
		Mockito.when(request.paramsResolver(Mockito.any())).thenReturn(request);
		Mockito.when(request.uri()).thenReturn(uri);
		Mockito.when(request.method()).thenReturn(HttpMethod.GET);
		return request;
	}

	private static HttpServerResponse mockResponse() {
		HttpServerResponse response = Mockito.mock(HttpServerResponse.class);
		Mockito.when(response.sendFile(Mockito.any())).thenReturn(Mockito.mock(NettyOutbound.class));
		Mockito.when(response.sendNotFound()).thenReturn(Mono.empty());
		return response;
	}
}