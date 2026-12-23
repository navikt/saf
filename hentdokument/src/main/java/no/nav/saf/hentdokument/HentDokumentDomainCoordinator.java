package no.nav.saf.hentdokument;

import lombok.extern.slf4j.Slf4j;
import no.nav.saf.anticorruptionlayer.joark.domain.kode.VariantFormatCode;
import no.nav.saf.domain.HentDokument;
import no.nav.saf.domain.kode.Journalstatus;
import no.nav.saf.domain.kode.Tema;
import no.nav.saf.domain.tilgangsmodell.TilgangBruker;
import no.nav.saf.domain.tilgangsmodell.TilgangDokumentInfo;
import no.nav.saf.domain.tilgangsmodell.TilgangDokumentvariant;
import no.nav.saf.domain.tilgangsmodell.TilgangJournalpost;
import no.nav.saf.domain.tilgangsmodell.TilgangSak;
import no.nav.saf.exceptions.HentdokumentTilgangskontrollException;
import no.nav.saf.tilgangskontroll.SafRequestContext;
import no.nav.saf.tilgangskontroll.pep.PepAnswer;
import no.nav.saf.tilgangskontroll.pep.Pep;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.EnumSet;

import static no.nav.saf.domain.kode.Tema.FRI;
import static no.nav.saf.domain.kode.Tema.MOB;
import static no.nav.saf.domain.kode.Tema.OPA;
import static no.nav.saf.domain.kode.Tema.REH;
import static no.nav.saf.domain.kode.Tema.RVE;
import static no.nav.saf.domain.kode.Tema.SAA;
import static no.nav.saf.domain.kode.Tema.SAP;
import static no.nav.saf.domain.kode.Tema.UKJ;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep1gDenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep2DenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep2dDenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep3DenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep4DenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep5DenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep6dDenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep7dDenyReason;
import static no.nav.saf.tilgangskontroll.pep.DenyReasonFactory.createPep8DenyReason;

@Slf4j
@Component
public class HentDokumentDomainCoordinator {

	private static final EnumSet<Tema> DISCONTINUED_TEMA = EnumSet.of(FRI, MOB, OPA, REH, RVE, SAA, SAP);

	private final HentDokumentAntiCorruptionLayer hentDokumentAntiCorruptionLayer;
	private final HentDokumentTilgangService hentDokumentTilgangService;
	private final Pep<TilgangBruker> pep1g;
	private final Pep<TilgangSak> pep2;
	private final Pep<TilgangSak> pep2d;
	private final Pep<TilgangSak> pep3;
	private final Pep<TilgangJournalpost> pep4;
	private final Pep<TilgangDokumentInfo> pep5;
	private final Pep<TilgangDokumentvariant> pep6d;
	private final Pep<TilgangSak> pep7d;
	private final Pep<TilgangSak> pep8d;
	private final HentDokumentSporbarhetslogger hentDokumentSporbarhetslogger;

	@Autowired
	public HentDokumentDomainCoordinator(HentDokumentAntiCorruptionLayer hentDokumentAntiCorruptionLayer,
										 HentDokumentTilgangService hentDokumentTilgangService,
										 Pep<TilgangBruker> pep1g,
										 Pep<TilgangSak> pep2,
										 Pep<TilgangSak> pep2d,
										 Pep<TilgangSak> pep3,
										 Pep<TilgangJournalpost> pep4,
										 Pep<TilgangDokumentInfo> pep5,
										 Pep<TilgangDokumentvariant> pep6d,
										 Pep<TilgangSak> pep7d,
										 Pep<TilgangSak> pep8d) {
		this.hentDokumentAntiCorruptionLayer = hentDokumentAntiCorruptionLayer;
		this.hentDokumentTilgangService = hentDokumentTilgangService;
		this.pep1g = pep1g;
		this.pep2 = pep2;
		this.pep2d = pep2d;
		this.pep3 = pep3;
		this.pep4 = pep4;
		this.pep5 = pep5;
		this.pep6d = pep6d;
		this.pep7d = pep7d;
		this.pep8d = pep8d;
		this.hentDokumentSporbarhetslogger = new HentDokumentSporbarhetslogger();
	}

	public HentDokument hentDokument(final String journalpostId, final String dokumentInfoId, final String variantFormat, final SafRequestContext safRequestContext) {
		return hentDokumentInternal(journalpostId, dokumentInfoId, variantFormat, safRequestContext, false);
	}

	public HentDokument hentDokumentTvangsgrunnlag(String journalpostId, String dokumentInfoId, String variantFormat, SafRequestContext safRequestContext) {
		return hentDokumentInternal(journalpostId, dokumentInfoId, variantFormat, safRequestContext, true);
	}

	private HentDokument hentDokumentInternal(String journalpostId, String dokumentInfoId, String variantFormat, SafRequestContext safRequestContext, boolean erTvangsgrunnlag) {
		HentDokumentTilgang hentDokumentTilgang = hentDokumentTilgangService.hentDokumentTilgang(journalpostId, dokumentInfoId, VariantFormatCode.fromString(variantFormat));
		VariantFormatCode valgtVariantFormat = hentDokumentTilgang.variantFormat();


		if (erTvangsgrunnlag) {
			doTilgangskontroll(hentDokumentTilgang, safRequestContext, false);
			hentDokumentSporbarhetslogger.logPermitTvangsgrunnlag(journalpostId, dokumentInfoId, valgtVariantFormat.name(), hentDokumentTilgang, safRequestContext);
		} else {
			doTilgangskontroll(hentDokumentTilgang, safRequestContext, true);
			if (safRequestContext.isUserIdNavAnsatt()) {
				hentDokumentSporbarhetslogger.logPermit(journalpostId, dokumentInfoId, valgtVariantFormat.name(), hentDokumentTilgang, safRequestContext);
			}
		}
		Tema tema = getTema(hentDokumentTilgang);
		if (DISCONTINUED_TEMA.contains(tema)) {
			log.info("hentdokument henter dokument på avsluttet tema={}, journalpostId={}, dokumentInfoId={}, varianformat={}, isUserIdNavAnsatt={}", tema, journalpostId, dokumentInfoId, variantFormat, safRequestContext.isUserIdNavAnsatt());
		}
		return hentDokumentAntiCorruptionLayer.hentDokument(dokumentInfoId, valgtVariantFormat);
	}

	private void doTilgangskontroll(HentDokumentTilgang hentDokumentTilgang, SafRequestContext safRequestContext, boolean sjekkTematilgang) {
		TilgangSak tilgangSak = hentDokumentTilgang.tilgangSak();
		TilgangJournalpost tilgangJournalpost = hentDokumentTilgang.tilgangJournalpost();
		PepAnswer pep1gResponse = pep1g.hasAccessWithAnswer(hentDokumentTilgang.tilgangBruker(), safRequestContext);
		if (pep1gResponse.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep1gDenyReason(safRequestContext, pep1gResponse), pep1gResponse);
		}

		PepAnswer pep2Response = pep2.hasAccessWithAnswer(tilgangSak, safRequestContext);
		if (sjekkTematilgang && pep2Response.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep2DenyReason(safRequestContext), pep2Response);
		}

		PepAnswer pep3Response = pep3.hasAccessWithAnswer(tilgangSak, safRequestContext);
		if (pep3Response.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep3DenyReason(safRequestContext), pep3Response);
		}

		if (tilgangJournalpost.getJournalstatus() != Journalstatus.MOTTATT && sjekkTematilgang) {
			PepAnswer pep2dResponse = pep2d.hasAccessWithAnswer(tilgangSak, safRequestContext);
			if (pep2dResponse.isDeny()) {
				throw new HentdokumentTilgangskontrollException(createPep2dDenyReason(safRequestContext, tilgangSak), pep2dResponse);
			}
		}

		PepAnswer pep4Response = pep4.hasAccessWithAnswer(tilgangJournalpost, safRequestContext);
		if (pep4Response.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep4DenyReason(safRequestContext), pep4Response);
		}

		PepAnswer pep5Response = pep5.hasAccessWithAnswer(hentDokumentTilgang.tilgangDokumentInfo(), safRequestContext);
		if (pep5Response.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep5DenyReason(safRequestContext), pep5Response);
		}

		PepAnswer pep6dResponse = pep6d.hasAccessWithAnswer(hentDokumentTilgang.tilgangDokumentvariant().orElse(null), safRequestContext);
		if (pep6dResponse.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep6dDenyReason(safRequestContext), pep6dResponse);
		}

		PepAnswer pep7dResponse = pep7d.hasAccessWithAnswer(tilgangSak, safRequestContext);
		if (pep7dResponse.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep7dDenyReason(safRequestContext), pep7dResponse);
		}

		PepAnswer pep8Response = pep8d.hasAccessWithAnswer(tilgangSak, safRequestContext);
		if (pep8Response.isDeny()) {
			throw new HentdokumentTilgangskontrollException(createPep8DenyReason(safRequestContext), pep8Response);
		}
	}

	private static @NonNull Tema getTema(HentDokumentTilgang hentDokumentTilgang) {
		TilgangSak tilgangSak = hentDokumentTilgang.tilgangSak();
		if (tilgangSak == null) {
			return UKJ;
		} else {
			return tilgangSak.getTema();
		}
	}
}
