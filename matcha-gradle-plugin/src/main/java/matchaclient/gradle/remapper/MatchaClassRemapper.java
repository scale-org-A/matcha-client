package matchaclient.gradle.remapper;

import lombok.Getter;
import matchaclient.gradle.mapping.model.JarMapping;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Wraps ASM's ClassRemapper with Mixin-annotation awareness, so a @Mixin class's target-relative
 * annotation arguments (the "method"/"value" string literals in @Inject, @Redirect, @ModifyArg,
 * @ModifyArgs, @ModifyVariable, @ModifyConstant, @Shadow, @Accessor and @Invoker) get rewritten to
 * obfuscated references directly in the compiled bytecode -- eliminating the need for a runtime-parsed
 * refmap JSON entirely. @Overwrite needs no argument rewriting: its own method name/descriptor IS the
 * reference, and remapping the method itself (done by the ordinary ClassRemapper member-rename pass)
 * is the whole job.
 *
 * This class owns the class-level visit (capturing @Mixin's target(s) and dispatching field/method
 * visits); the field- and method-scoped remapping logic itself lives in MatchaFieldRemapper and
 * MatchaMethodRemapper respectively, which read mixinTargets() back from here since @Mixin's targets
 * are only known once its annotation has been visited (always before any member, per class-file
 * order) and may still be needed by every member visited afterward.
 */
public class MatchaClassRemapper extends ClassRemapper {
	private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";

	@Getter	private final MappingRemapper mappingRemapper;
	@Getter	private final JarMapping jarMapping;
	@Getter	private String[] mixinTargets = new String[0];
	@Getter	private String className;

	public MatchaClassRemapper(ClassVisitor classVisitor, JarMapping jarMapping, ClassHierarchy hierarchy) {
		this(classVisitor, new MappingRemapper(jarMapping, hierarchy), jarMapping);
	}

	private MatchaClassRemapper(ClassVisitor classVisitor, MappingRemapper mappingRemapper, JarMapping jarMapping) {
		super(Opcodes.ASM9, classVisitor, mappingRemapper);
		this.mappingRemapper = mappingRemapper;
		this.jarMapping = jarMapping;
	}

	@Override
	public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
		this.className = name;
		this.mappingRemapper.setCurrentMixin(name, this.mixinTargets);
		super.visit(version, access, name, signature, superName, interfaces);
	}

	@Override
	public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
		AnnotationVisitor delegate = super.visitAnnotation(descriptor, visible);

		if (MIXIN_ANNOTATION.equals(descriptor)) {
			return captureMixinTargets(delegate);
		}

		return delegate;
	}

	private AnnotationVisitor captureMixinTargets(AnnotationVisitor delegate) {
		List<String> targets = new ArrayList<>();

		return new AnnotationVisitor(Opcodes.ASM9, delegate) {
			@Override
			public AnnotationVisitor visitArray(String name) {
				AnnotationVisitor arrayDelegate = super.visitArray(name);

				if ("value".equals(name)) {
					return new AnnotationVisitor(Opcodes.ASM9, arrayDelegate) {
						@Override
						public void visit(String innerName, Object value) {
							if (value instanceof Type) {
								targets.add(((Type) value).getInternalName());
							}

							super.visit(innerName, value);
						}

						@Override
						public void visitEnd() {
							mixinTargets = targets.toArray(new String[0]);
							mappingRemapper.setCurrentMixin(className, mixinTargets);
							super.visitEnd();
						}
					};
				}

				return arrayDelegate;
			}
		};
	}

	@Override
	public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
		return new MatchaFieldRemapper(this, access, name, descriptor, signature, value);
	}

	@Override
	public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
		return new MatchaMethodRemapper(this, access, name, descriptor, signature, exceptions);
	}

	FieldVisitor visitFieldDirect(int access, String name, String descriptor, String signature, Object value) {
		return super.visitField(access, name, descriptor, signature, value);
	}

	MethodVisitor visitMethodDirect(int access, String name, String descriptor, String signature, String[] exceptions) {
		return super.visitMethod(access, name, descriptor, signature, exceptions);
	}
}
