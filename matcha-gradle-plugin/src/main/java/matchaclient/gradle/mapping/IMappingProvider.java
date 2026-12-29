package matchaclient.gradle.mapping;

/**
 * Supplies a set of class/method/field renames to a MappingAcceptor. This mirrors the shape of
 * tiny-remapper's own IMappingProvider so every existing provider/consumer in this codebase keeps its
 * logic unchanged after the switch to our own ASM-based remapping engine -- only the import moves.
 */
public interface IMappingProvider {
	void load(MappingAcceptor acceptor);

	final class Member {
		public final String owner;
		public final String name;
		public final String desc;

		public Member(String owner, String name, String desc) {
			this.owner = owner;
			this.name = name;
			this.desc = desc;
		}
	}

	interface MappingAcceptor {
		void acceptClass(String srcName, String dstName);

		void acceptMethod(Member method, String dstName);

		void acceptMethodArg(Member method, int lvIndex, String dstName);

		void acceptMethodVar(Member method, int lvIndex, int startOpIdx, int asmIndex, String dstName);

		void acceptField(Member field, String dstName);
	}
}
