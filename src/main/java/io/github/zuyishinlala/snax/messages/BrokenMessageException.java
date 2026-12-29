package io.github.zuyishinlala.snax.messages;

/** Reading this message again will never help, so it goes to the dead-letter topic. */
public class BrokenMessageException extends RuntimeException {

	BrokenMessageException(String message, Throwable cause) {
		super(message, cause);
	}

}
