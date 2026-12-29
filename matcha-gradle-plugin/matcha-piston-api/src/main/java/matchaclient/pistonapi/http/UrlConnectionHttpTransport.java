package matchaclient.pistonapi.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class UrlConnectionHttpTransport implements HttpTransport {
	private static final int BUFFER_SIZE = 8192;

	private final int connectTimeoutMillis;
	private final int readTimeoutMillis;

	public UrlConnectionHttpTransport() {
		this(15_000, 30_000);
	}

	public UrlConnectionHttpTransport(int connectTimeoutMillis, int readTimeoutMillis) {
		this.connectTimeoutMillis = connectTimeoutMillis;
		this.readTimeoutMillis = readTimeoutMillis;
	}

	@Override
	public String getString(String url) throws IOException {
		HttpURLConnection connection = open(url);

		try (InputStream input = openInput(connection)) {
			ByteArrayOutputStream buffer = new ByteArrayOutputStream();
			copy(input, buffer);
			return buffer.toString(StandardCharsets.UTF_8.name());
		} finally {
			connection.disconnect();
		}
	}

	@Override
	public void downloadToFile(String url, Path destination) throws IOException {
		HttpURLConnection connection = open(url);

		Path tempFile = Files.createTempFile(destination.getParent(), destination.getFileName().toString(), ".tmp");

		try (InputStream input = openInput(connection)) {
			Files.copy(input, tempFile, StandardCopyOption.REPLACE_EXISTING);
			Files.move(tempFile, destination, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			connection.disconnect();
			Files.deleteIfExists(tempFile);
		}
	}

	private HttpURLConnection open(String url) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setRequestMethod("GET");
		connection.setConnectTimeout(connectTimeoutMillis);
		connection.setReadTimeout(readTimeoutMillis);
		connection.setInstanceFollowRedirects(true);
		return connection;
	}

	private InputStream openInput(HttpURLConnection connection) throws IOException {
		int status = connection.getResponseCode();

		if (status != HttpURLConnection.HTTP_OK) {
			throw new IOException("Unexpected status code " + status + " for " + connection.getURL());
		}

		return connection.getInputStream();
	}

	private static void copy(InputStream input, OutputStream output) throws IOException {
		byte[] buffer = new byte[BUFFER_SIZE];
		int read;

		while ((read = input.read(buffer)) != -1) {
			output.write(buffer, 0, read);
		}
	}
}
