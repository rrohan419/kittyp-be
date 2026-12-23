/**
 * @author rrohan419@gmail.com
 */
package com.kittyp.common.util;

import java.io.InputStream;
import java.net.Socket;
import java.net.http.HttpClient;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * @author rrohan419@gmail.com 
 */
@Configuration
public class RestClientConfig {

	@Bean
	@Primary
	RestClient restClient() {
		return RestClient
				.builder()
				.defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	@Bean(name = "smsRestClient")
	RestClient smsRestClient() {
		HttpClient httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofMillis(3000))
				.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(Duration.ofMillis(5000));
		return RestClient.builder()
				.requestFactory(factory)
				.defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	@Bean(name = "msvcRestClient")
	RestClient msvcRestClient(
			@Value("${app.msvc.connect-timeout-ms:3000}") long connectTimeoutMs,
			@Value("${app.msvc.read-timeout-ms:5000}") long readTimeoutMs) {
		HttpClient.Builder builder = HttpClient.newBuilder()
				.connectTimeout(Duration.ofMillis(Math.max(500L, connectTimeoutMs)))
				.followRedirects(HttpClient.Redirect.NEVER)
				.sslContext(msvcSslContext());
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(builder.build());
		factory.setReadTimeout(Duration.ofMillis(Math.max(500L, readTimeoutMs)));
		return RestClient.builder()
				.requestFactory(factory)
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	/**
	 * msvc.maharashtra.gov.in serves a leaf certificate without its GlobalSign intermediate.
	 * Preserves full default JVM PKIX root validation and hostname verification by supplying
	 * only the public intermediate certificate when the server omits it.
	 */
	private static SSLContext msvcSslContext() {
		try {
			TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			tmf.init((KeyStore) null);
			X509ExtendedTrustManager defaultTm = null;
			for (TrustManager tm : tmf.getTrustManagers()) {
				if (tm instanceof X509ExtendedTrustManager ext) {
					defaultTm = ext;
					break;
				}
			}
			if (defaultTm == null) {
				throw new IllegalStateException("No default X509ExtendedTrustManager available");
			}
			X509Certificate intermediate;
			try (InputStream in = new ClassPathResource("certs/gsrsaovsslca2018.crt").getInputStream()) {
				intermediate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
			}
			X509ExtendedTrustManager delegate = defaultTm;
			X509ExtendedTrustManager chainCompletingTm = new X509ExtendedTrustManager() {
				@Override
				public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
						throws CertificateException {
					delegate.checkClientTrusted(chain, authType, socket);
				}

				@Override
				public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
						throws CertificateException {
					delegate.checkClientTrusted(chain, authType, engine);
				}

				@Override
				public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
					delegate.checkClientTrusted(chain, authType);
				}

				@Override
				public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
						throws CertificateException {
					try {
						delegate.checkServerTrusted(chain, authType, socket);
					} catch (CertificateException ex) {
						X509Certificate[] completed = maybeAppendIntermediate(chain, intermediate);
						if (completed == null) {
							throw ex;
						}
						delegate.checkServerTrusted(completed, authType, socket);
					}
				}

				@Override
				public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
						throws CertificateException {
					try {
						delegate.checkServerTrusted(chain, authType, engine);
					} catch (CertificateException ex) {
						X509Certificate[] completed = maybeAppendIntermediate(chain, intermediate);
						if (completed == null) {
							throw ex;
						}
						delegate.checkServerTrusted(completed, authType, engine);
					}
				}

				@Override
				public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
					try {
						delegate.checkServerTrusted(chain, authType);
					} catch (CertificateException ex) {
						X509Certificate[] completed = maybeAppendIntermediate(chain, intermediate);
						if (completed == null) {
							throw ex;
						}
						delegate.checkServerTrusted(completed, authType);
					}
				}

				@Override
				public X509Certificate[] getAcceptedIssuers() {
					return delegate.getAcceptedIssuers();
				}
			};
			SSLContext sslContext = SSLContext.getInstance("TLS");
			sslContext.init(null, new TrustManager[] { chainCompletingTm }, null);
			return sslContext;
		} catch (Exception e) {
			throw new IllegalStateException("Failed to initialize MSVC SSLContext", e);
		}
	}

	private static X509Certificate[] maybeAppendIntermediate(
			X509Certificate[] chain, X509Certificate intermediate) {
		if (chain == null || chain.length != 1) {
			return null;
		}
		if (!chain[0].getIssuerX500Principal().equals(intermediate.getSubjectX500Principal())) {
			return null;
		}
		return new X509Certificate[] { chain[0], intermediate };
	}
}
