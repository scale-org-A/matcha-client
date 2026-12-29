package matchaclient.pistonapi.http;

import java.io.IOException;
import java.nio.file.Path;

public interface HttpTransport {
	String getString(String url) throws IOException;

	void downloadToFile(String url, Path destination) throws IOException;
}
