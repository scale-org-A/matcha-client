package matchaclient.client.realtime;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * Builds the {@link SSLContext} the client's realtime connection trusts.
 *
 * <p>{@code matcha-realtime-server} runs on a self-signed development certificate -- there is
 * no public CA to vouch for a service that only ever runs on localhost during development.
 * Connecting with the JVM's default trust store therefore always fails with a PKIX path
 * error, since nothing in the system trust anchors covers it. Rather than disable certificate
 * validation outright (which would trust literally anything presenting itself as the realtime
 * server), this loads exactly that one bundled certificate into its own trust store, so the
 * connection is still authenticated -- just against this specific development cert instead of
 * the public CA hierarchy.
 */
public final class RealtimeServerTrust {
	private static final String CERT_RESOURCE = "/matcha/realtime-dev.crt";

	private RealtimeServerTrust() {
	}

	public static SSLContext build() throws IOException, CertificateException, KeyStoreException,
			NoSuchAlgorithmException, java.security.KeyManagementException {
		Certificate certificate;

		try (InputStream stream = RealtimeServerTrust.class.getResourceAsStream(CERT_RESOURCE)) {
			if (stream == null) {
				throw new IOException("bundled realtime server certificate missing from resources: " + CERT_RESOURCE);
			}

			certificate = CertificateFactory.getInstance("X.509").generateCertificate(stream);
		}

		KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
		trustStore.load(null, null);
		trustStore.setCertificateEntry("matcha-realtime-dev", certificate);

		TrustManagerFactory trustManagerFactory =
				TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
		trustManagerFactory.init(trustStore);

		SSLContext context = SSLContext.getInstance("TLS");
		context.init(null, trustManagerFactory.getTrustManagers(), null);

		return context;
	}
}
