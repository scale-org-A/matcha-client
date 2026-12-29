package matchaclient.client.server;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * Decodes a server's base64 icon -- the same field {@code ServerListEntryNormal} reads, filled
 * in by {@link net.minecraft.client.network.OldServerPinger} once a ping response arrives -- into
 * a GL texture the multiplayer screen can draw.
 *
 * <p>Results are cached for the process lifetime, keyed by the base64 string itself: the same
 * icon is requested every frame a row is on screen, and re-decoding a PNG that many times would
 * be wasteful.
 */
public final class ServerIconLoader {
	private static final Map<String, ResourceLocation> CACHE = new ConcurrentHashMap<>();

	private ServerIconLoader() {
	}

	/**
	 * The texture for a server's base64-encoded icon, or null while nothing has been decoded
	 * yet -- no ping response received, or the data is malformed.
	 */
	public static ResourceLocation forBase64(String base64) {
		if (base64 == null || base64.isEmpty()) return null;

		ResourceLocation cached = CACHE.get(base64);

		if (cached != null) return cached;

		try {
			byte[] bytes = Base64.getDecoder().decode(base64);
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));

			if (image == null) return null;

			DynamicTexture texture = new DynamicTexture(image.getWidth(), image.getHeight());

			image.getRGB(0, 0, image.getWidth(), image.getHeight(), texture.getTextureData(), 0, image.getWidth());
			texture.updateDynamicTexture();

			ResourceLocation location = Minecraft.getMinecraft().getTextureManager()
					.getDynamicTextureLocation("matcha_server_icon_" + CACHE.size(), texture);

			CACHE.put(base64, location);

			return location;
		} catch (Exception e) {
			// Malformed icon data; treated the same as no icon at all.
			return null;
		}
	}
}
