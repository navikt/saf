package no.nav.saf.endpoints.rest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.FORBIDDEN)
public class IkkeGodkjentForUtleveringTvangsgrunnlagException extends RuntimeException {
	public IkkeGodkjentForUtleveringTvangsgrunnlagException(String message) {
		super(message);
	}
}
