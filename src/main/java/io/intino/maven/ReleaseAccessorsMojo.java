package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.ResolutionScope;

/** Generates, packages and deploys accessor artifacts to the server's configured Maven repository. */
@Mojo(name = "release-accessors", requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public final class ReleaseAccessorsMojo extends ExportMojo {
	@Override public void execute() throws MojoExecutionException {
		exportAccessors(true);
	}
}
