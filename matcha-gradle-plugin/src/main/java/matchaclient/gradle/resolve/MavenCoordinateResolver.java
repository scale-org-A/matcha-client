package matchaclient.gradle.resolve;

import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;

import java.io.File;

/**
 * Resolves a single Maven coordinate (optionally with a classifier, e.g. "group:artifact:version:classifier")
 * to a file on disk using Gradle's own dependency resolution, so it benefits from the project's configured
 * repositories and Gradle's dependency cache.
 */
public final class MavenCoordinateResolver {
	private final Project project;

	public MavenCoordinateResolver(Project project) {
		this.project = project;
	}

	public File resolve(String coordinate) {
		Dependency dependency = project.getDependencies().create(coordinate);
		Configuration configuration = project.getConfigurations().detachedConfiguration(dependency);
		configuration.setTransitive(false);

		return configuration.getSingleFile();
	}
}
