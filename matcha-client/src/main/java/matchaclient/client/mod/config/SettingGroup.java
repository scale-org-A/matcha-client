package matchaclient.client.mod.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field whose own {@link Setting} fields should be folded into the owning mod's
 * configuration.
 *
 * <p>Used for shared holders such as {@code HudPosition}, so a HUD element's placement
 * persists through the same file as the rest of its settings without every mod redeclaring
 * the fields.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface SettingGroup {
	/** Whether the group's settings appear in the settings menu. */
	boolean visible() default true;
}
