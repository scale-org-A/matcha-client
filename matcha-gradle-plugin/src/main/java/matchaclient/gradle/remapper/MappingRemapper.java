package matchaclient.gradle.remapper;

import lombok.RequiredArgsConstructor;
import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;
import org.objectweb.asm.commons.Remapper;

import java.util.ArrayList;
import java.util.List;


@RequiredArgsConstructor
public final class MappingRemapper extends Remapper {
	private final JarMapping mappings;
	private final ClassHierarchy hierarchy;

	/**
	 * The @Mixin class currently being visited (if any) and its target(s) -- see
	 * MatchaClassRemapper.mixinTargets(). Set by MatchaClassRemapper before any field/method instruction
	 * in that class's bodies is visited, since a @Shadow member's field/method REFS inside the mixin's
	 * own method bodies still carry the mixin class itself as their "owner" (only the member's
	 * DECLARATION is target-relative-renamed by MatchaFieldRemapper/MatchaMethodRemapper -- the
	 * constant-pool field/method refs used by GETFIELD/INVOKEVIRTUAL instructions elsewhere in the same
	 * class are untouched by that rename and go through this ordinary mapFieldName/mapMethodName path
	 * instead, with owner == the mixin class, which never has its own JarMapping entry).
	 */
	private String currentMixinClass;
	private String[] currentMixinTargets = new String[0];

	public void setCurrentMixin(String className, String[] mixinTargets) {
		this.currentMixinClass = className;
		this.currentMixinTargets = mixinTargets;
	}

	@Override
	public String map(String internalName) {
		ClassMapping classMapping = this.mappings.getClass(internalName);

		if (classMapping == null) {
			return super.map(internalName);
		}

		return classMapping.toName;
	}

	@Override
	public String mapFieldName(String owner, String name, String descriptor) {
		for (String candidateOwner : getOwnerAndSupertypes(owner)) {
			ClassMapping classMapping = this.mappings.getClass(candidateOwner);

			if (classMapping == null) {
				continue;
			}

			FieldMapping fieldMapping = classMapping.getField(name, descriptor);

			if (fieldMapping == null) {
				// Falls back to a descriptor-less lookup: MCP's SRG field entries carry no descriptor at
				// all (only fields.csv's searge name, keyed by name alone), so FieldMapping.fromDescriptor
				// is null for every MCP field and never matches a real JVM descriptor here.
				fieldMapping = classMapping.getField(name, null);
			}

			if (fieldMapping != null) {
				return fieldMapping.toName;
			}
		}

		return super.mapFieldName(owner, name, descriptor);
	}

	@Override
	public String mapMethodName(String owner, String name, String descriptor) {
		for (String candidateOwner : getOwnerAndSupertypes(owner)) {
			ClassMapping classMapping = this.mappings.getClass(candidateOwner);

			if (classMapping == null) {
				continue;
			}

			MethodMapping methodMapping = classMapping.getMethod(name, descriptor);

			if (methodMapping != null) {
				return methodMapping.toName;
			}
		}

		return super.mapMethodName(owner, name, descriptor);
	}

	/**
	 * A field/method access site's static owner type may be a subclass that doesn't itself declare the
	 * member -- SRG only records a mapping on the declaring class, so an exact-owner-only lookup silently
	 * misses inherited members (e.g. DynamicTexture calling AbstractTexture's getGlTextureId()). Walks
	 * owner itself first (the common case), then every supertype in the jar's own class hierarchy.
	 *
	 * When owner is the @Mixin class currently being visited, its own target(s) are walked too -- a
	 * @Shadow member's field/method refs inside the mixin's own method bodies are compiled with the
	 * mixin class itself as owner (see setCurrentMixin), and the mixin class has no JarMapping entry of
	 * its own, only its target(s) do.
	 */
	private List<String> getOwnerAndSupertypes(String owner) {
		List<String> candidates = new ArrayList<>();
		candidates.add(owner);
		candidates.addAll(this.hierarchy.supertypesOf(owner));

		if (owner.equals(this.currentMixinClass)) {
			for (String target : this.currentMixinTargets) {
				candidates.add(target);
				candidates.addAll(this.hierarchy.supertypesOf(target));
			}
		}

		return candidates;
	}
}
