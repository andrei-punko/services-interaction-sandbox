package by.andd3dfx.templateapp;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ContextConfiguration;

/**
 * Verifies that articles-service really requires a valid client certificate:
 * mutual TLS is negotiated at the handshake level, so these checks work on raw TLS sockets
 * and do not depend on HTTP status handling.
 *
 * <p>Certificates are produced by {@code scripts/generate-certs.sh} into {@code _cert/generated}
 * (gitignored); the store password is the script default {@code changeit}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers = IntegrationTestInitializer.class)
class MutualTlsTest {

    private static final Path CERTS_DIR = Path.of("../_cert/generated");
    private static final String PASSWORD =
        System.getenv().getOrDefault("CERT_PASSWORD", "changeit");
    private static final String TLS_PROTOCOL = "TLSv1.2";

    @LocalServerPort
    private int port;

    @Test
    void shouldAcceptConnectionWithClientCertificateSignedBySandboxCa() throws Exception {
        try (SSLSocket socket = openSocket(createSslContext(true))) {
            socket.startHandshake();

            // The server certificate is the one issued by the sandbox CA
            assertThat(socket.getSession().getPeerCertificates().length, is(2));
        }
    }

    @Test
    void shouldRejectConnectionWithoutClientCertificate() throws Exception {
        try (SSLSocket socket = openSocket(createSslContext(false))) {
            SSLHandshakeException exception = assertThrows(SSLHandshakeException.class, socket::startHandshake);

            // TLS 1.2 alert raised by the server because no client certificate was presented
            assertThat(exception.getMessage(), containsString("handshake_failure"));
        }
    }

    private SSLSocket openSocket(SSLContext sslContext) throws IOException {
        SSLSocket socket = (SSLSocket) sslContext.getSocketFactory().createSocket("localhost", port);
        socket.setSoTimeout(5_000);
        // TLSv1.2 keeps the handshake synchronous: a rejected client certificate
        // is reported by startHandshake() instead of the first read.
        socket.setEnabledProtocols(new String[]{TLS_PROTOCOL});
        return socket;
    }

    private SSLContext createSslContext(boolean withClientCertificate) throws Exception {
        KeyStore trustStore = loadKeyStore(CERTS_DIR.resolve("facade-service-truststore.p12"));
        TrustManagerFactory trustManagerFactory =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagerFactory.init(trustStore);

        KeyManager[] keyManagers = null;
        if (withClientCertificate) {
            KeyStore clientKeyStore = loadKeyStore(CERTS_DIR.resolve("facade-service.p12"));
            KeyManagerFactory keyManagerFactory =
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagerFactory.init(clientKeyStore, PASSWORD.toCharArray());
            keyManagers = keyManagerFactory.getKeyManagers();
        }

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagers, trustManagerFactory.getTrustManagers(), null);
        return sslContext;
    }

    private KeyStore loadKeyStore(Path path) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream inputStream = Files.newInputStream(path)) {
            keyStore.load(inputStream, PASSWORD.toCharArray());
        }
        return keyStore;
    }
}
