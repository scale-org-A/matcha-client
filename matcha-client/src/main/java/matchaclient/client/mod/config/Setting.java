package matchaclient.client.mod.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a mod field as a user-configurable setting.
 *
 * <p>The field keeps its natural type -- {@code boolean}, {@code int}, {@code float},
 * {@code double}, {@code String} or {@link java.awt.Color} -- so the owning mod reads it
 * directly with no wrapper indirection on the render path. The field's initializer is its
 * default value; there is no default declared here.
 *
 * <pre>
 * &#64;Setting(id = "key_width", name = "Key Width", min = 8, max = 64)
 * public float keyWidth = 32;
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Setting {
	/** Stable key used in the saved JSON. Changing it orphans previously saved values. */
	String id();

	/** Label shown in the settings menu. */
	String name();

	/** Optional longer explanation shown beneath the name. */
	String description() default "";

	/** Lower bound for numeric settings. */
	double min() default 0d;

	/** Upper bound for numeric settings. Left at 0 to mean "no explicit range". */
	double max() default 0d;

	/** Slider granularity for numeric settings; 0 lets the control pick a sensible step. */
	double step() default 0d;

	/**
	 * Unit shown after a numeric value, such as {@code "s"} or {@code "%"}. Without one a
	 * slider reads as a bare number, which does not say what it measures.
	 */
	String unit() default "";

	/**
	 * The {@link #id()} of a boolean setting that must be enabled for this one to apply.
	 * Dependent settings are hidden in the menu while their condition is off.
	 */
	String visibleIf() default "";

	/** Ordering hint within a mod's settings list; lower sorts first. */
	int order() default 100;
}
