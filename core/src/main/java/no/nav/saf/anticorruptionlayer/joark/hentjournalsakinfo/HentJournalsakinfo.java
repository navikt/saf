package no.nav.saf.anticorruptionlayer.joark.hentjournalsakinfo;

import lombok.extern.slf4j.Slf4j;
import no.nav.saf.anticorruptionlayer.joark.hentjournalsakinfo.rjoark900.FinnJournalposterRequestTo;
import no.nav.saf.anticorruptionlayer.joark.hentjournalsakinfo.rjoark900.FinnJournalposterResponseTo;
import no.nav.saf.config.SafProperties;
import no.nav.saf.exceptions.SafFunctionalException;
import no.nav.saf.exceptions.SafTechnicalException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

import static java.lang.String.format;
import static no.nav.saf.integration.token.NaisTexasAndCallIdRequestInterceptor.TARGET_SCOPE;


@Slf4j
@Service
@Validated
public class HentJournalsakinfo {

	private final RestClient hentJournalSakInfoRestClient;
	private final SafProperties.Endpoints endpoints;
	private final JsonMapper jsonMapper;

	@Autowired
	public HentJournalsakinfo(final SafProperties safProperties,
							  JsonMapper jsonMapper,
							  final RestClient hentJournalSakInfoRestClient) {
		this.endpoints = safProperties.getEndpoints();
		this.jsonMapper = jsonMapper;
		this.hentJournalSakInfoRestClient = hentJournalSakInfoRestClient.mutate()
				.baseUrl(endpoints.getDokarkiv().getUrl())
				.build();

	}

	public FinnJournalposterResponseTo finnJournalposter(FinnJournalposterRequestTo request) {
		try {
			return hentJournalSakInfoRestClient.post()
					.uri("/hentjournalsakinfo/finnjournalposter")
					.attribute(TARGET_SCOPE, endpoints.getDokarkiv().getScope())
					.body(request)
					.retrieve()
					.onStatus(HttpStatusCode::isError, (_, response) -> handleError(response))
					.body(FinnJournalposterResponseTo.class);
		} catch (Exception e) {
			log.error("Kall mot finnJournalposter feilet teknisk med feilmelding={}", e.getMessage(), e);
			throw e;
		}
	}

	private void handleError(ClientHttpResponse response) throws IOException {
		ProblemDetail problemDetail = jsonMapper.readValue(response.getBody(), ProblemDetail.class);
		if (response.getStatusCode().is4xxClientError()) {
			throw new SafFunctionalException(format("finnJournalposter feilet funksjonelt med statusKode=%s. Feilmelding=%s",
					response.getStatusCode(), problemDetail.getDetail()));
		}
		throw new SafTechnicalException(format("finnJournalposter feilet teknisk med statusKode=%s. Feilmelding=%s",
				problemDetail.getStatus(), problemDetail.getDetail()));
	}
}
