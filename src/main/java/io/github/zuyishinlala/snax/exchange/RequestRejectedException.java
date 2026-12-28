package io.github.zuyishinlala.snax.exchange;

/** The request was refused and nothing changed. */
public class RequestRejectedException extends RuntimeException {

	public enum Reason {
		INVALID, NOT_FOUND, CONFLICT
	}

	private final Reason reason;

	public RequestRejectedException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

}
