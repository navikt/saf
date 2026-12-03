package no.nav.saf.tvangsgrunnlag;


import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import no.nav.saf.anticorruptionlayer.joark.safintern.DokarkivConsumer;
import no.nav.saf.anticorruptionlayer.joark.safintern.journalpost.ArkivJournalpost;
import no.nav.saf.domain.HentDokument;
import no.nav.saf.exceptions.DokumentIkkeFunnetException;
import no.nav.saf.exceptions.HentdokumentTilgangskontrollException;
import no.nav.saf.exceptions.JournalpostIkkeFunnetException;
import no.nav.saf.exceptions.UgyldigInputException;
import no.nav.saf.tilgangskontroll.SafRequestContext;
import no.nav.security.token.support.core.api.ProtectedWithClaims;
import no.nav.security.token.support.core.context.TokenValidationContextHolder;
import no.nav.saf.hentdokument.HentDokumentDomainCoordinator;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

import static no.nav.saf.tilgangskontroll.SafSecurityContext.ISSUER_AZUREV2;
import static no.nav.saf.util.LogSanitizer.removeUnsafeChars;
import static no.nav.saf.util.MDCConstants.DOKUMENT_INFO_ID;
import static no.nav.saf.util.MDCConstants.JOURNALPOST_ID;
import static no.nav.saf.util.MDCUtility.addMdcData;
import static org.apache.commons.lang3.StringUtils.isNumeric;


@ProtectedWithClaims(issuer = ISSUER_AZUREV2, claimMap = {"roles=" + TvangsgrunnlagDokumentController.TVANGSGRUNNLAG_ROLE_CLAIM})
@Slf4j
@RestController
@RequestMapping("rest/")
public class TvangsgrunnlagDokumentController {
	public static final String TVANGSGRUNNLAG_ROLE_CLAIM = "tvangsgrunnlag";
	private static final String TVANGSGRUNNLAG_KEY = "tvangsgrunnlag_kravid";

	private final HentDokumentDomainCoordinator hentDokumentDomainCoordinator;
	private final TokenValidationContextHolder tokenValidationContextHolder;
	private final DokarkivConsumer dokarkivConsumer;

	public TvangsgrunnlagDokumentController(HentDokumentDomainCoordinator hentDokumentDomainCoordinator,
											TokenValidationContextHolder tokenValidationContextHolder,
											DokarkivConsumer dokarkivConsumer) {
		this.hentDokumentDomainCoordinator = hentDokumentDomainCoordinator;
		this.tokenValidationContextHolder = tokenValidationContextHolder;
		this.dokarkivConsumer = dokarkivConsumer;
	}


	@GetMapping(value = {
		"henttvangsgrunnlag/{journalpostId}/{dokumentInfoId}"
	})
	public ResponseEntity<byte[]> getDokumentBelongingToTvangsgrunnlag(
		@Parameter(name = "journalpostId", description = "ID-en til journalposten.", example = "453997590", required = true) @PathVariable String journalpostId,
		@Parameter(name = "dokumentInfoId", description = "ID-en til dokumentet.", example = "454179226", required = true) @PathVariable String dokumentInfoId
	) {
		validateInput(journalpostId, dokumentInfoId);
		final SafRequestContext safRequestContext = new SafRequestContext(null, null,
			tokenValidationContextHolder.getTokenValidationContext()
		);
		addMdcData(safRequestContext);
		log.info("hentTvangsgrunnlag har mottatt kall. journalpostId={}, dokumentInfoId={}", journalpostId, dokumentInfoId);
		try {
			mdcSporing(journalpostId, dokumentInfoId);
			// TODO: sjekk tilleggsopplysninger for journalpost i DB
			ArkivJournalpost journalpost = dokarkivConsumer.journalpostById(journalpostId, Set.of("tilleggsopplysninger"));
			if (!journalpost.tilleggsopplysninger().containsKey(TVANGSGRUNNLAG_KEY)) {
				throw new IkkeGodkjentForUtleveringTvangsgrunnlagException("Journalpost har ikke tilleggsopplysning med KEY=" + TVANGSGRUNNLAG_KEY);
			}
			HentDokument response = hentDokumentDomainCoordinator.hentDokument(journalpostId, dokumentInfoId, null, safRequestContext);
			String valgtVariantFormat = response.getVariantFormat();

			log.info("hentTvangsgrunnlag hentet dokument. journalpostId={}, dokumentInfoId={}, variantFormat={}", journalpostId, dokumentInfoId, valgtVariantFormat);

			return ResponseEntity.ok()
				.contentType(response.getMediaType())
				.header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=" + dokumentInfoId + "_" + response.getVariantFormat() + response.getExtension())
				.body(response.getDokument());
		} catch (UgyldigInputException e) {
			log.warn("hentTvangsgrunnlag hentet ikke dokument. journalpostId={}, dokumentInfoId={}. Ugyldig input til tjenesten: " + e.getMessage(), journalpostId, dokumentInfoId);
			throw e;
		} catch (HentdokumentTilgangskontrollException | IkkeGodkjentForUtleveringTvangsgrunnlagException e) {
			log.warn("hentTvangsgrunnlag hentet ikke dokument. journalpostId={}, dokumentInfoId={}. Tilgang ble avvist av grunn: " + e.getMessage(), journalpostId, dokumentInfoId);
			throw e;
		} catch (JournalpostIkkeFunnetException | DokumentIkkeFunnetException e) {
			log.warn("hentTvangsgrunnlag fant ikke dokument tilknyttet journalpost. journalpostId={}, dokumentInfoId={}. " + e.getMessage(), journalpostId, dokumentInfoId);
			throw e;
		} catch (Exception e) {
			log.error("hentTvangsgrunnlag hentet ikke dokument. journalpostId={}, dokumentInfoId={}. Ukjent teknisk feil: " + e.getMessage(), journalpostId, dokumentInfoId);
			throw e;
		}
	}

	private void validateInput(String journalpostId, String dokumentInfoId) {
		if (!isNumeric(journalpostId)) {
			throw new UgyldigInputException("journalpostId må være et tall. journalpostId=" + removeUnsafeChars(journalpostId));
		}
		if (!isNumeric(dokumentInfoId)) {
			throw new UgyldigInputException("dokumentInfoId må være et tall. dokumentInfoId=" + removeUnsafeChars(dokumentInfoId));
		}
	}

	private void mdcSporing(String journalpostId, String dokumentInfoId) {
		MDC.put(JOURNALPOST_ID, journalpostId);
		MDC.put(DOKUMENT_INFO_ID, dokumentInfoId);
	}
}