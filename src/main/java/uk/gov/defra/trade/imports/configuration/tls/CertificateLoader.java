package uk.gov.defra.trade.imports.configuration.tls;

import java.util.Base64;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import uk.gov.defra.trade.imports.logging.LogFields;
import uk.gov.defra.trade.imports.logging.NamedValuesText;

import java.io.ByteArrayInputStream;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

/**
 * Loads the X.509 certificate held base64-encoded in {@code cdp.certificate}.
 */
@Component
@Slf4j
public class CertificateLoader {

    private final String certificate;

    public CertificateLoader(@Value("${cdp.certificate}") String certificate) {
        this.certificate = certificate;
    }

    /**
     * Decodes and parses the configured certificate.
     *
     * @return the certificate, or null when none is configured or it does not parse
     */
    public X509Certificate loadCustomCertificate() {
        X509Certificate cert = null;
        if (certificate == null || certificate.isEmpty()) {
            log.info("No custom certificates to load");
            return cert;
        }

        byte[] certData = Base64.getDecoder().decode(certificate);

        CertificateFactory cf;
        try {
            cf = CertificateFactory.getInstance("X.509");
        } catch (CertificateException e) {
            throw new IllegalStateException("Cannot initialize certificate factory", e);
        }

        try {
            ByteArrayInputStream certStream = new ByteArrayInputStream(certData);
            cert = (X509Certificate) cf.generateCertificate(certStream);

            log.atInfo()
                .addKeyValue(
                    LogFields.TENANT_MESSAGE,
                    NamedValuesText.of("subject", cert.getSubjectX500Principal().getName()))
                .log("Successfully loaded certificate");

        } catch (CertificateException e) {
            log.error("Failed to parse the custom certificate; continuing without it", e);
        }

        return cert;
    }

}
