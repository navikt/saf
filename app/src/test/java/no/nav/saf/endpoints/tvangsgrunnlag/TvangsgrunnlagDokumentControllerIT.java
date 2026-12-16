package no.nav.saf.endpoints.tvangsgrunnlag;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import no.nav.saf.endpoints.AbstractItest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static java.nio.charset.StandardCharsets.UTF_8;
import static no.nav.saf.hentdokument.HentDokumentAntiCorruptionLayer.HENTDOKUMENT_TILGANG_FIELDS;
import static no.nav.saf.tvangsgrunnlag.TvangsgrunnlagDokumentController.TVANGSGRUNNLAG_KEY;
import static no.nav.saf.tvangsgrunnlag.TvangsgrunnlagDokumentController.TVANGSGRUNNLAG_ROLE_CLAIM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.CONTENT_TYPE;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_PDF;
import static org.springframework.http.MediaType.APPLICATION_PDF_VALUE;

class TvangsgrunnlagDokumentControllerIT extends AbstractItest {

	private static final String JOURNALPOST_ID = "400000000";
	private static final String DOKUMENT_ID = "500000000";
	private static final String JOURNALPOST_PATH = "/dokarkiv/journalpost/journalpostId/" + JOURNALPOST_ID;
	private static final String DOKUMENTINFO_PATH = JOURNALPOST_PATH + "/dokumentInfoId/" + DOKUMENT_ID;
	private static final String DOKUMENT_PATH = "/dokarkiv/hentdokument/" + DOKUMENT_ID + "/ARKIV";
	private static final byte[] DOKUMENT = "TestThis".getBytes(UTF_8);

	private final Logger auditLogger = (Logger) LoggerFactory.getLogger("hentdokument_sporbarhetslogg");
	private final ListAppender<ILoggingEvent> auditAppender = new ListAppender<>();

	@BeforeEach
	void setup() {
		auditAppender.start();
		auditLogger.addAppender(auditAppender);
		setupHappyPathAzureToken();
		tilgangskontrollPermit();
		stubPdl();
		stubFor(get(urlPathEqualTo(DOKUMENTINFO_PATH))
			.withQueryParam("fields", equalTo(String.join(",", HENTDOKUMENT_TILGANG_FIELDS)))
			.willReturn(aResponse()
				.withHeader(CONTENT_TYPE, APPLICATION_JSON_VALUE)
				.withBodyFile("safintern/journalpostdokumentinfo/journalpost-dokumentinfo-sak-happy.json")));
		stubFor(get(DOKUMENT_PATH)
			.willReturn(aResponse()
				.withHeader(CONTENT_TYPE, APPLICATION_PDF_VALUE)
				.withBody(DOKUMENT)));
	}

	@AfterEach
	void tearDownAuditAppender() {
		auditLogger.detachAppender(auditAppender);
		auditAppender.stop();
	}

	@Test
	void shouldReturnDokumentWhenRequiredTilleggsopplysningIsPresent() {
		stubTilleggsopplysninger(Map.of(TVANGSGRUNNLAG_KEY, "krav-123"));

		EntityExchangeResult<byte[]> response = callHentTvangsgrunnlag();

		assertThat(response.getStatus()).isEqualTo(OK);
		assertThat(response.getResponseHeaders().getContentType()).isEqualTo(APPLICATION_PDF);
		assertThat(response.getResponseHeaders().getContentDisposition().getType()).isEqualTo("inline");
		assertThat(response.getResponseHeaders().getContentDisposition().getFilename()).isEqualTo(DOKUMENT_ID + "_ARKIV.pdf");
		assertThat(response.getResponseBody()).isEqualTo(DOKUMENT);
		verify(1, getRequestedFor(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger")));
		verify(1, getRequestedFor(urlPathEqualTo(DOKUMENT_PATH)));

		assertThat(auditAppender.list).hasSize(1);
		assertThat(auditAppender.list.getFirst().getFormattedMessage())
			.startsWith("CEF:0|joark|saf_hentdokument|1.0|audit:access|Tvangsgrunnlag utlevert dokument som gjelder bruker|INFO|")
			.contains(
				"duid=11111111111",
				"suid=dev-itest:isa:gosys",
				"shost=dev-itest:isa:gosys",
				"act=hentdokument_tvangsgrunnlag",
				"flexString1=" + JOURNALPOST_ID,
				"flexString1Label=journalpostId",
				"flexString2=" + DOKUMENT_ID,
				"flexString2Label=dokumentInfoId",
				"cs3=ARKIV",
				"cs3Label=variantformat",
				"cs6=HJE",
				"cs6Label=tema"
			);
	}

	@Test
	void shouldReturnForbiddenWhenRequiredTilleggsopplysningIsMissing() {
		stubTilleggsopplysninger(Map.of("annen_nokkel", "krav-123"));

		EntityExchangeResult<byte[]> response = callHentTvangsgrunnlag();

		assertThat(response.getStatus()).isEqualTo(FORBIDDEN);
		verify(1, getRequestedFor(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger")));
		verify(0, getRequestedFor(urlPathEqualTo(DOKUMENTINFO_PATH)));
		verify(0, getRequestedFor(urlPathEqualTo(DOKUMENT_PATH)));
		assertThat(auditAppender.list).isEmpty();
	}

	private void stubTilleggsopplysninger(Map<String, String> tilleggsopplysninger) {
		stubFor(get(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger"))
			.willReturn(aResponse()
				.withHeader(CONTENT_TYPE, APPLICATION_JSON_VALUE)
				.withBody(jsonMapper.writeValueAsString(Map.of("tilleggsopplysninger", tilleggsopplysninger)))));
	}

	private EntityExchangeResult<byte[]> callHentTvangsgrunnlag() {
		String subject = UUID.randomUUID().toString();
		String token = jwt(subject, Map.of(
			"oid", subject,
			"sub", subject,
			"azp_name", "dev-itest:isa:gosys",
			"roles", List.of(TVANGSGRUNNLAG_ROLE_CLAIM, "dokument_tema_hje")
		));
		return restTestClient.get()
			.uri("/rest/henttvangsgrunnlag/" + JOURNALPOST_ID + "/" + DOKUMENT_ID)
			.headers(headers -> headers.setBearerAuth(token))
			.exchange()
			.returnResult(byte[].class);
	}
}
