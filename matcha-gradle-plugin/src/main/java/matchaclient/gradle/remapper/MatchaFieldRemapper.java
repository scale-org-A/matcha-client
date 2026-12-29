package matchaclient.gradle.remapper;

import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.FieldNode;

/**
 * Buffers a single field of a @Mixin class so its complete set of annotations is known before deciding
 * whether it carries @Shadow (a null-name FieldNode/visitEnd pass would otherwise only learn that
 * AFTER visitField has already returned a delegate, i.e. too late to have already told
 * ClassRemapper/super.visitField the final, possibly target-relative-renamed name).
 *
 * ClassRemapper (and MappingRemapper.mapFieldName) can only remap a member using the class currently
 * being visited as the "owner" -- but a @Shadow member's mapping entry is keyed by the @Mixin's TARGET
 * class (e.g. net/minecraft/client/Minecraft), never by the mixin class itself (e.g.
 * matchaclient/client/mixin/MixinGuiIngame). Left to ClassRemapper's default behavior, a @Shadow
 * field's owner-scoped lookup misses and the name is left completely unchanged. This resolves the
 * correct target-relative name once the field is fully visited, directly against the @Mixin's
 * already-captured target(s) (MatchaClassRemapper.mixinTargets(), populated from @Mixin before any
 * member is visited, per class-file order) -- but ONLY when @Shadow is confirmed present, rather than
 * whenever the name happens to collide with an entry in the target's mapping set.
 */
final class MatchaFieldRemapper extends FieldNode {
	static final String SHADOW_ANNOTATION = "Lorg/spongepowered/asm/mixin/Shadow;";

	private final MatchaClassRemapper owner;

	MatchaFieldRemapper(MatchaClassRemapper owner, int access, String name, String descriptor, String signature, Object value) {
		super(Opcodes.ASM9, access, name, descriptor, signature, value);
		this.owner = owner;
	}

	@Override
	public void visitEnd() {
		super.visitEnd();

		// @Shadow's rename is target-relative (keyed by the @Mixin's TARGET class, never the mixin class
		// itself -- see resolveShadowOverride). Every other field -- whether it's a plain field on an
		// ordinary, non-mixin class, or a mixin class's own non-@Shadow field -- is renamed the ordinary
		// way ClassRemapper always does: looked up under the class CURRENTLY being visited.
		String finalName = hasShadow()
				? resolveShadowOverride(owner, name, desc)
				: owner.getMappingRemapper().mapFieldName(owner.getClassName(), name, desc);
		FieldVisitor delegate = owner.visitFieldDirect(access, finalName, desc, signature, value);

		if (delegate != null) {
			replayInto(delegate);
		}
	}

	private void replayInto(FieldVisitor delegate) {
		if (visibleAnnotations != null) {
			for (AnnotationNode annotation : visibleAnnotations) {
				annotation.accept(delegate.visitAnnotation(annotation.desc, true));
			}
		}

		if (invisibleAnnotations != null) {
			for (AnnotationNode annotation : invisibleAnnotations) {
				annotation.accept(delegate.visitAnnotation(annotation.desc, false));
			}
		}

		if (attrs != null) {
			for (org.objectweb.asm.Attribute attribute : attrs) {
				delegate.visitAttribute(attribute);
			}
		}

		delegate.visitEnd();
	}

	private boolean hasShadow() {
		return containsAnnotation(visibleAnnotations) || containsAnnotation(invisibleAnnotations);
	}

	private static boolean containsAnnotation(java.util.List<AnnotationNode> annotations) {
		if (annotations == null) {
			return false;
		}

		for (AnnotationNode annotation : annotations) {
			if (SHADOW_ANNOTATION.equals(annotation.desc)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * Returns the target-relative rename for this field, or its original name if unmapped/not
	 * applicable (no @Mixin target has a differing mapping entry for this name+descriptor, or more than
	 * one target disagrees on what it should be renamed to).
	 *
	 * A multi-target @Mixin (e.g. @Mixin({A.class, B.class})) is legal and used in practice, so this
	 * can't simply refuse to handle it -- every target is checked, and as long as at most one distinct
	 * rename comes back, it's applied. Only a genuine conflict (two-plus targets disagreeing on the
	 * renamed name) falls back to the original name, since there's no principled way to pick a winner
	 * between them.
	 */
	private static String resolveShadowOverride(MatchaClassRemapper owner, String name, String descriptor) {
		String[] mixinTargets = owner.getMixinTargets();
		MappingRemapper mappingRemapper = owner.getMappingRemapper();
		String resolved = null;

		for (String targetOwner : mixinTargets) {
			String mapped = mappingRemapper.mapFieldName(targetOwner, name, descriptor);

			if (mapped.equals(name)) {
				continue;
			}

			if (resolved != null && !resolved.equals(mapped)) {
				// Two targets disagree on the rename -- genuinely ambiguous, keep the original name.
				return name;
			}

			resolved = mapped;
		}

		return resolved != null ? resolved : name;
	}
}
