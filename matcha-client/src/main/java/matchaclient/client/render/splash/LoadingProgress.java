package matchaclient.client.render.splash;

/**
 * Where startup work reports what it is doing, so the splash screen can show it.
 *
 * <p>Set by whichever thread is doing the loading and read by the render thread each frame,
 * hence the volatile fields. Steps report themselves rather than being timed from outside,
 * because only the code doing the work knows when it has actually finished.
 */
public final class LoadingProgress {
	/** Short description of the current step. */
	private static volatile String status = "Starting";

	/** Rough completion in {@code [0, 1]}. */
	private static volatile float progress;

	private LoadingProgress() {
	}

	public static void set(String status, float progress) {
		LoadingProgress.status = status;
		LoadingProgress.progress = progress;
	}

	public static String getStatus() {
		return status;
	}

	public static float getProgress() {
		return progress;
	}
}
