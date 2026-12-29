package matchaclient.client.realtime;

import lombok.Getter;

import java.io.IOException;

@Getter
public final class RealtimeServerException extends IOException {
	private final String code;

	public RealtimeServerException(String code, String message) {
		super(message == null || message.isEmpty() ? code : message);
		this.code = code == null ? "" : code;
	}
}
