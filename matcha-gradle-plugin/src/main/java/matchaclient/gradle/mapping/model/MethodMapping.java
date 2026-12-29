package matchaclient.gradle.mapping.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class MethodMapping {
	public final String fromName;
	public final String fromDescriptor;
	public final String toName;
	public final String javadoc;

	private final Map<Integer, ParameterMapping> parameters = new HashMap<>();
	private final Map<Long, LocalVariableMapping> localVariables = new HashMap<>();

	public MethodMapping(String fromName, String fromDescriptor, String toName, String javadoc) {
		this.fromName = fromName;
		this.fromDescriptor = fromDescriptor;
		this.toName = toName;
		this.javadoc = javadoc;
	}

	public void addParameter(ParameterMapping parameterMapping) {
		this.parameters.put(parameterMapping.index, parameterMapping);
	}

	/**
	 * startOffset disambiguates two locals sharing the same LVT slot (e.g. sequential for-loop
	 * counters); pass 0 when the source mapping format doesn't record one -- fine as long as no two
	 * locals sharing that slot in the same method both omit it.
	 */
	public void addLocalVariable(LocalVariableMapping localVariableMapping) {
		this.localVariables.put(key(localVariableMapping.lvtIndex, localVariableMapping.startOffset), localVariableMapping);
	}

	@Nullable
	public ParameterMapping getParameter(int index) {
		return this.parameters.get(index);
	}

	@Nullable
	public LocalVariableMapping getLocalVariable(int lvtIndex, int startOffset) {
		return this.localVariables.get(key(lvtIndex, startOffset));
	}

	public Collection<ParameterMapping> parameters() {
		return this.parameters.values();
	}

	public Collection<LocalVariableMapping> localVariables() {
		return this.localVariables.values();
	}

	private static long key(int lvtIndex, int startOffset) {
		return ((long) lvtIndex << 32) | (startOffset & 0xFFFFFFFFL);
	}
}
