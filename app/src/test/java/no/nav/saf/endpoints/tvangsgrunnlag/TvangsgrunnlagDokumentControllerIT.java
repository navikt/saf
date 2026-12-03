package no.nav.saf.endpoints.tvangsgrunnlag;

import no.nav.saf.endpoints.AbstractItest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;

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

	@BeforeEach
	void setup() {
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

	@Test
	void shouldReturnDokumentWhenRequiredTilleggsopplysningIsPresent() {
		stubTilleggsopplysninger(Map.of("tvangsgrunnlag_kravid", "krav-123"));

		ResponseEntity<byte[]> response = callHentTvangsgrunnlag();

		assertThat(response.getStatusCode()).isEqualTo(OK);
		assertThat(response.getHeaders().getContentType()).isEqualTo(APPLICATION_PDF);
		assertThat(response.getHeaders().getContentDisposition().getType()).isEqualTo("inline");
		assertThat(response.getHeaders().getContentDisposition().getFilename()).isEqualTo(DOKUMENT_ID + "_ARKIV.pdf");
		assertThat(response.getBody()).isEqualTo(DOKUMENT);
		verify(1, getRequestedFor(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger")));
		verify(1, getRequestedFor(urlPathEqualTo(DOKUMENT_PATH)));
	}

	@Test
	void shouldReturnForbiddenWhenRequiredTilleggsopplysningIsMissing() {
		stubTilleggsopplysninger(Map.of("annen_nokkel", "krav-123"));

		ResponseEntity<byte[]> response = callHentTvangsgrunnlag();

		assertThat(response.getStatusCode()).isEqualTo(FORBIDDEN);
		verify(1, getRequestedFor(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger")));
		verify(0, getRequestedFor(urlPathEqualTo(DOKUMENTINFO_PATH)));
		verify(0, getRequestedFor(urlPathEqualTo(DOKUMENT_PATH)));
	}

	private void stubTilleggsopplysninger(Map<String, String> tilleggsopplysninger) {
		stubFor(get(urlPathEqualTo(JOURNALPOST_PATH))
			.withQueryParam("fields", equalTo("tilleggsopplysninger"))
			.willReturn(aResponse()
				.withHeader(CONTENT_TYPE, APPLICATION_JSON_VALUE)
				.withBody(jsonMapper.writeValueAsString(Map.of("tilleggsopplysninger", tilleggsopplysninger)))));
	}

	private ResponseEntity<byte[]> callHentTvangsgrunnlag() {
		String subject = UUID.randomUUID().toString();
		String token = jwt(subject, Map.of(
			"oid", subject,
			"sub", subject,
			"azp_name", "dev-itest:isa:gosys",
			"roles", List.of(TVANGSGRUNNLAG_ROLE_CLAIM, "dokument_tema_hje")
		));
		RequestEntity<Void> request = RequestEntity
			.get("/rest/henttvangsgrunnlag/" + JOURNALPOST_ID + "/" + DOKUMENT_ID)
			.headers(headers -> headers.setBearerAuth(token))
			.build();
		return restTemplate.exchange(request, byte[].class);
	}
}
