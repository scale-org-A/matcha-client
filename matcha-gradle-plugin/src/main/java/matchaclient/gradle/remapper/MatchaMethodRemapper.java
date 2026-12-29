package matchaclient.gradle.remapper;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.LocalVariableMapping;
import matchaclient.gradle.mapping.model.MethodMapping;
import matchaclient.gradle.mapping.model.ParameterMapping;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;

/**
 * Buffers a single method of a @Mixin class so its complete set of annotations is known before deciding
 * whether it carries @Shadow/@Overwrite (a MethodVisitor pass would otherwise only learn that AFTER
 * visitMethod has already returned a delegate, i.e. too late to have already told
 * ClassRemapper/super.visitMethod the final, possibly target-relative-renamed name). Once the name is
 * resolved at visitEnd(), the buffered method (already rewritten in place -- see visitAnnotation/
 * visitLocalVariable/visitParameter below, which mutate the buffer as it's built rather than waiting
 * for a separate replay pass) is accepted into the real, correctly-named delegate MethodVisitor.
 *
 * This method's own MethodMapping (used for local variable/parameter renaming) is looked up by
 * (declaring class, name, descriptor) using the method's ORIGINAL (pre-@Shadow/@Overwrite-rename) name
 * -- local variable/parameter renames are always recorded against the method's own declaring class in
 * the mapping set under its own original name (unlike @Shadow/@Overwrite members, whose renames are
 * recorded against the mixin's TARGET class), since locals/parameters aren't a concept Mixin's
 * target-substitution applies to at all.
 */
final class MatchaMethodRemapper extends MethodNode {
	static final String OVERWRITE_ANNOTATION = "Lorg/spongepowered/asm/mixin/Overwrite;";
	static final String AT_ANNOTATION = "Lorg/spongepowered/asm/mixin/injection/At;";
	static final String ACCESSOR_ANNOTATION = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
	static final String INVOKER_ANNOTATION = "Lorg/spongepowered/asm/mixin/gen/Invoker;";

	// @Shadow itself has no "method"/"value" target-name element at all (only prefix/remap/aliases) --
	// its target is always the annotated member's OWN name, remapped directly via the shadow/overwrite
	// member-rename pass. Only the @Inject family carries a "method" (or "at.target") string that needs
	// rewriting.
	static final List<String> TARGET_STRING_ANNOTATIONS = java.util.Arrays.asList(
			"Lorg/spongepowered/asm/mixin/injection/Inject;",
			"Lorg/spongepowered/asm/mixin/injection/Redirect;",
			"Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
			"Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
			"Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
			"Lorg/spongepowered/asm/mixin/injection/ModifyConstant;"
	);

	private final MatchaClassRemapper owner;
	private final MethodMapping methodMapping;
	private int parameterIndex;

	MatchaMethodRemapper(MatchaClassRemapper owner, int access, String name, String descriptor, String signature, String[] exceptions) {
		super(Opcodes.ASM9, access, name, descriptor, signature, exceptions);
		this.owner = owner;
		this.methodMapping = findMethodMapping(owner, name, descriptor);
	}

	@Nullable
	private static MethodMapping findMethodMapping(MatchaClassRemapper owner, String methodName, String methodDescriptor) {
		ClassMapping classMapping = owner.getJarMapping().getClass(owner.getClassName());
		return classMapping != null ? classMapping.getMethod(methodName, methodDescriptor) : null;
	}

	@Override
	public void visitEnd() {
		super.visitEnd();

		String finalName = remapMethodName();
		MethodVisitor delegate = owner.visitMethodDirect(access, finalName, desc, signature, exceptions == null ? null : exceptions.toArray(new String[0]));

		if (delegate != null) {
			accept(delegate);
		}
	}

	/**
	 * @Shadow/@Overwrite's rename is target-relative (keyed by the @Mixin's TARGET class, never the
	 * mixin class itself -- see remapShadowOrOverwriteMethod). Every other method -- whether it's a
	 * plain method on an ordinary, non-mixin class, or a mixin class's own non-@Shadow/@Overwrite method
	 * (e.g. an @Inject handler) -- is renamed the ordinary way ClassRemapper always does: looked up under
	 * the class CURRENTLY being visited.
	 */
	private String remapMethodName() {
		return hasShadowOrOverwrite()
				? remapShadowOrOverwriteMethod(owner, name, desc)
				: owner.getMappingRemapper().mapMethodName(owner.getClassName(), name, desc);
	}

	private boolean hasShadowOrOverwrite() {
		return containsAnnotation(visibleAnnotations) || containsAnnotation(invisibleAnnotations);
	}

	private static boolean containsAnnotation(List<AnnotationNode> annotations) {
		if (annotations == null) {
			return false;
		}

		for (AnnotationNode annotation : annotations) {
			if (MatchaFieldRemapper.SHADOW_ANNOTATION.equals(annotation.desc) || OVERWRITE_ANNOTATION.equals(annotation.desc)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * Returns the target-relative rename for this method, or its original name if unmapped/not
	 * applicable (no @Mixin target has a differing mapping entry for this name+descriptor, or more than
	 * one target disagrees on what it should be renamed to).
	 *
	 * A multi-target @Mixin (e.g. @Mixin({A.class, B.class})) is legal and used in practice, so this
	 * can't simply refuse to handle it -- but unlike a BARE (unqualified) reference elsewhere in this
	 * class, this isn't actually ambiguous in the common case: every target is checked, and as long as
	 * at most one distinct rename comes back, it's applied. Only a genuine conflict (two-plus targets
	 * disagreeing on the renamed name) falls back to the original name, since there's no principled way
	 * to pick a winner between them.
	 */
	private static String remapShadowOrOverwriteMethod(MatchaClassRemapper owner, String name, String descriptor) {
		String[] mixinTargets = owner.getMixinTargets();
		MappingRemapper mappingRemapper = owner.getMappingRemapper();
		String resolved = null;

		for (String targetOwner : mixinTargets) {
			String mapped = mappingRemapper.mapMethodName(targetOwner, name, descriptor);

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

	@Override
	public AnnotationVisitor visitAnnotation(String annotationDescriptor, boolean visible) {
		AnnotationVisitor delegate = super.visitAnnotation(annotationDescriptor, visible);

		if (TARGET_STRING_ANNOTATIONS.contains(annotationDescriptor)) {
			return remapTargetStrings(delegate);
		}

		if (ACCESSOR_ANNOTATION.equals(annotationDescriptor)) {
			return remapAccessor(delegate);
		}

		if (INVOKER_ANNOTATION.equals(annotationDescriptor)) {
			return remapInvoker(delegate);
		}

		return delegate;
	}

	/**
	 * Renamed per the mapping set when this method has a LocalVariableMapping for this slot -- keyed by
	 * LVT index (start's bytecode offset disambiguates two locals sharing a reused slot; a fixed 0 is
	 * used here since ASM's visitLocalVariable exposes start only as a Label, not yet resolved to an
	 * offset at this point in the visit). Otherwise, a name surviving from an obfuscated/decompiled
	 * source (or synthesized by the compiler) isn't necessarily a valid Java identifier, so it's
	 * sanitized into a synthetic but valid placeholder instead, so downstream tooling that assumes
	 * well-formed identifiers (IDEs, decompilers, mixin annotation processors) doesn't choke on it.
	 */
	@Override
	public void visitLocalVariable(String localName, String localDescriptor, String localSignature, Label start, Label end, int index) {
		LocalVariableMapping mapping = methodMapping != null ? methodMapping.getLocalVariable(index, 0) : null;
		String renamed = mapping != null ? mapping.toName : (isValidIdentifier(localName) ? localName : "var" + index);
		super.visitLocalVariable(renamed, localDescriptor, localSignature, start, end, index);
	}

	@Override
	public void visitParameter(String parameterName, int parameterAccess) {
		int index = parameterIndex++;
		ParameterMapping mapping = methodMapping != null ? methodMapping.getParameter(index) : null;
		String renamed = mapping != null ? mapping.toName : (isValidIdentifier(parameterName) ? parameterName : "arg" + index);
		super.visitParameter(renamed, parameterAccess);
	}

	private static boolean isValidIdentifier(String name) {
		if (name == null || name.isEmpty() || name.equals("this")) {
			return true;
		}

		if (!Character.isJavaIdentifierStart(name.charAt(0))) {
			return false;
		}

		for (int i = 1; i < name.length(); i++) {
			if (!Character.isJavaIdentifierPart(name.charAt(i))) {
				return false;
			}
		}

		return true;
	}

	private static String deriveAccessorFieldName(String methodName) {
		String fieldName = stripPrefix(methodName, "get");

		if (fieldName == null) {
			fieldName = stripPrefix(methodName, "is");
		}

		if (fieldName == null) {
			fieldName = stripPrefix(methodName, "set");
		}

		return fieldName;
	}

	private static String deriveInvokerMethodName(String methodName) {
		String targetName = stripPrefix(methodName, "invoke");

		if (targetName == null) {
			targetName = stripPrefix(methodName, "call");
		}

		return targetName;
	}

	/**
	 * Mixin's own accessor-name derivation (MixinAccessor$AccessorInfo/InvokerInfo) decapitalizes the
	 * first remaining letter after stripping the prefix -- "getWidth" -> "width", not "Width".
	 */
	private static String stripPrefix(String methodName, String prefix) {
		if (!methodName.startsWith(prefix) || methodName.length() <= prefix.length()) {
			return null;
		}

		String remainder = methodName.substring(prefix.length());
		return Character.toLowerCase(remainder.charAt(0)) + remainder.substring(1);
	}

	/**
	 * @Accessor's "value" (its sole/default element, so it's compiled as a scalar String constant, NOT
	 * an array like @Inject's "method" -- ClassRemapper never routes a scalar element through
	 * visitArray) names the TARGET FIELD to generate a getter/setter for. When "value" is present, it's
	 * remapped as a bare field name. When ABSENT, Mixin derives the field name itself at runtime by
	 * stripping a get/is/set prefix from the accessor method's own name (e.g. getWidth -> width) -- but
	 * that derivation would run against the ALREADY-obfuscated target class using the un-remapped
	 * Java-side name, which never matches. So an absent "value" has the derived field name resolved and
	 * remapped here, and a "value" element is synthesized into the annotation (Mixin re-reads whichever
	 * value ends up in the compiled annotation, explicit or not) so the runtime never has to guess.
	 */
	private AnnotationVisitor remapAccessor(AnnotationVisitor delegate) {
		return new AnnotationVisitor(Opcodes.ASM9, delegate) {
			private boolean sawValue;

			@Override
			public void visit(String elementName, Object value) {
				if ("value".equals(elementName) && value instanceof String) {
					sawValue = true;
					String translated = translateBareFieldReference((String) value);
					super.visit(elementName, translated != null ? translated : value);
					return;
				}

				super.visit(elementName, value);
			}

			@Override
			public void visitEnd() {
				if (!sawValue) {
					String derivedName = deriveAccessorFieldName(name);
					String translated = derivedName != null ? translateBareFieldReference(derivedName) : null;

					if (translated != null) {
						super.visit("value", translated);
					}
				}

				super.visitEnd();
			}
		};
	}

	/**
	 * @Invoker's "value" names the TARGET METHOD to generate an invoker for, using the same
	 * scalar-String/derivation rules as @Accessor above -- except the derivation strips an invoke/call
	 * prefix (e.g. invokeDrawGradientRect -> drawGradientRect) and the target method's descriptor is
	 * simply the invoker method's OWN descriptor, since an invoker's parameter/return types always
	 * mirror the target method exactly.
	 */
	private AnnotationVisitor remapInvoker(AnnotationVisitor delegate) {
		return new AnnotationVisitor(Opcodes.ASM9, delegate) {
			private boolean sawValue;

			@Override
			public void visit(String elementName, Object value) {
				if ("value".equals(elementName) && value instanceof String) {
					sawValue = true;
					String translated = translateBareMethodReference((String) value);
					super.visit(elementName, translated != null ? translated : value);
					return;
				}

				super.visit(elementName, value);
			}

			@Override
			public void visitEnd() {
				if (!sawValue) {
					String derivedName = deriveInvokerMethodName(name);
					String translated = derivedName != null ? translateBareMethodReference(derivedName) : null;

					if (translated != null) {
						super.visit("value", translated);
					}
				}

				super.visitEnd();
			}
		};
	}

	private String translateBareFieldReference(String fieldName) {
		String[] mixinTargets = owner.getMixinTargets();

		if (mixinTargets.length != 1) {
			return null;
		}

		String mapped = owner.getMappingRemapper().mapFieldName(mixinTargets[0], fieldName, null);
		return !mapped.equals(fieldName) ? mapped : null;
	}

	/**
	 * Unlike @Inject/@Redirect's bare method references (which must synthesize a descriptor onto the
	 * rewritten string, since Mixin's MemberInfo would otherwise search the obfuscated class by bare
	 * name alone), an @Invoker's own descriptor already unambiguously matches the target method's real
	 * descriptor -- Mixin resolves an invoker target by name+descriptor together, using the invoker
	 * method's descriptor directly, so no bare descriptor-less ambiguity exists here in the first place.
	 */
	private String translateBareMethodReference(String referenceMethodName) {
		String[] mixinTargets = owner.getMixinTargets();

		if (mixinTargets.length != 1) {
			return null;
		}

		String targetOwner = mixinTargets[0];
		String mapped = owner.getMappingRemapper().mapMethodName(targetOwner, referenceMethodName, desc);

		return !mapped.equals(referenceMethodName) ? mapped : null;
	}

	/**
	 * The @Inject family (@Inject/@Redirect/@ModifyArg/@ModifyArgs/@ModifyVariable/@ModifyConstant)
	 * carries its target reference under "method" -- a bare method/field name-or-descriptor string
	 * resolved against the @Mixin's target class(es). @Redirect (and any of the family that specifies an
	 * injection point) additionally carries one or more nested @At annotations (directly under "at", or
	 * wrapped in an array for @ModifyArgs's multiple injection points) whose own "target" member is a
	 * fully-qualified "Owner;name(desc)" or "Owner;fieldName:desc" reference to an ARBITRARY class (not
	 * necessarily the mixin's own target), so it's remapped independently below.
	 */
	private AnnotationVisitor remapTargetStrings(AnnotationVisitor delegate) {
		return new AnnotationVisitor(Opcodes.ASM9, delegate) {
			@Override
			public AnnotationVisitor visitArray(String arrayName) {
				AnnotationVisitor arrayDelegate = super.visitArray(arrayName);

				if ("method".equals(arrayName) || "value".equals(arrayName)) {
					return new AnnotationVisitor(Opcodes.ASM9, arrayDelegate) {
						@Override
						public void visit(String elementName, Object value) {
							if (value instanceof String) {
								String translated = translateReference((String) value);

								if (translated != null) {
									super.visit(elementName, translated);
									return;
								}
							}

							super.visit(elementName, value);
						}
					};
				}

				if ("at".equals(arrayName)) {
					return new AnnotationVisitor(Opcodes.ASM9, arrayDelegate) {
						@Override
						public AnnotationVisitor visitAnnotation(String elementName, String annotationDescriptor) {
							AnnotationVisitor nestedDelegate = super.visitAnnotation(elementName, annotationDescriptor);

							if (AT_ANNOTATION.equals(annotationDescriptor)) {
								return remapAtTarget(nestedDelegate);
							}

							return nestedDelegate;
						}
					};
				}

				return arrayDelegate;
			}

			@Override
			public AnnotationVisitor visitAnnotation(String memberName, String annotationDescriptor) {
				AnnotationVisitor nestedDelegate = super.visitAnnotation(memberName, annotationDescriptor);

				if ("at".equals(memberName) && AT_ANNOTATION.equals(annotationDescriptor)) {
					return remapAtTarget(nestedDelegate);
				}

				return nestedDelegate;
			}
		};
	}

	/**
	 * @At's "target" is a fully-qualified reference of the form "Lowner;name(desc)" (INVOKE/NEW) or
	 * "Lowner;fieldName:desc" (FIELD) -- the owner is written in descriptor syntax, WITH the leading
	 * "L" (unlike the bare internal-name form used by @Inject/@Redirect's "method" member) -- pointing
	 * at ANY class, not necessarily the enclosing @Mixin's own target, so the owner is parsed out of
	 * the string itself rather than taken from mixinTargets.
	 */
	private AnnotationVisitor remapAtTarget(AnnotationVisitor delegate) {
		return new AnnotationVisitor(Opcodes.ASM9, delegate) {
			@Override
			public void visit(String elementName, Object value) {
				if ("target".equals(elementName) && value instanceof String) {
					String translated = translateAtTarget((String) value);

					if (translated != null) {
						super.visit(elementName, translated);
						return;
					}
				}

				super.visit(elementName, value);
			}
		};
	}

	private String translateAtTarget(String target) {
		if (!target.startsWith("L")) {
			return null;
		}

		int ownerEnd = target.indexOf(';');

		if (ownerEnd < 0) {
			return null;
		}

		MappingRemapper mappingRemapper = owner.getMappingRemapper();
		String targetOwner = target.substring(1, ownerEnd);
		String mappedOwner = mappingRemapper.map(targetOwner);
		String rest = target.substring(ownerEnd + 1);

		int parenIndex = rest.indexOf('(');

		if (parenIndex >= 0) {
			String memberName = rest.substring(0, parenIndex);
			String descriptor = rest.substring(parenIndex);

			String mappedMethod = mappingRemapper.mapMethodName(targetOwner, memberName, descriptor);
			String mappedDescriptor = mappingRemapper.mapMethodDesc(descriptor);

			return "L" + mappedOwner + ";" + mappedMethod + mappedDescriptor;
		}

		int colonIndex = rest.indexOf(':');

		if (colonIndex >= 0) {
			String fieldName = rest.substring(0, colonIndex);
			String descriptor = rest.substring(colonIndex + 1);

			String mappedField = mappingRemapper.mapFieldName(targetOwner, fieldName, descriptor);

			return "L" + mappedOwner + ";" + mappedField + ":" + descriptor;
		}

		// Bare field name with no descriptor -- fall back to owner+name lookup only.
		String mappedField = mappingRemapper.mapFieldName(targetOwner, rest, null);
		return "L" + mappedOwner + ";" + mappedField;
	}

	private String translateReference(String literalReference) {
		String[] mixinTargets = owner.getMixinTargets();

		if (mixinTargets.length != 1) {
			// Multi-target or no-target mixins are ambiguous for a bare method/field name; leave as-is
			// rather than guess.
			return null;
		}

		MappingRemapper mappingRemapper = owner.getMappingRemapper();
		String targetOwner = mixinTargets[0];

		int parenIndex = literalReference.indexOf('(');
		String memberName = parenIndex >= 0 ? literalReference.substring(0, parenIndex) : literalReference;
		String descriptor = parenIndex >= 0 ? literalReference.substring(parenIndex) : null;

		if (descriptor != null) {
			String mappedMethod = mappingRemapper.mapMethodName(targetOwner, memberName, descriptor);

			if (mappedMethod.equals(memberName)) {
				return null;
			}

			return mappedMethod + mappingRemapper.mapMethodDesc(descriptor);
		}

		// No descriptor in the source annotation. Try a field rename first (unambiguous by name within
		// a class), then fall back to a method rename -- but the refmap-free replacement MUST still
		// attach a descriptor to the rewritten reference: Mixin's MemberInfo re-parses whatever string
		// comes back, and a descriptor-less method reference falls back to a bare-name search against
		// the OBFUSCATED class at runtime, which is ambiguous across overloads (obfuscated names are
		// frequently reused, e.g. many unrelated methods literally named "a") and can silently bind to
		// the wrong one.
		String mappedField = mappingRemapper.mapFieldName(targetOwner, memberName, null);

		if (!mappedField.equals(memberName)) {
			return mappedField;
		}

		ClassMapping classMapping = owner.getJarMapping().getClass(targetOwner);
		MethodMapping targetMethodMapping = classMapping != null ? classMapping.getMethod(memberName, null) : null;

		if (targetMethodMapping != null) {
			return targetMethodMapping.toName + mappingRemapper.mapMethodDesc(targetMethodMapping.fromDescriptor);
		}

		return null;
	}
}
