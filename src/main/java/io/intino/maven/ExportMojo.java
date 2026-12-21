package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.execution.MavenSession;

import java.nio.file.Path;

/** Produces Konos accessors before generated sources are compiled. */
@Mojo(name = "export", defaultPhase = LifecyclePhase.GENERATE_SOURCES, requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public class ExportMojo extends KonosMojo {
	@Parameter(defaultValue = "${session}", readonly = true, required = true)
	private MavenSession session;
	@Parameter(property = "intino.mavenExecutable", defaultValue = "mvn")
	private String mavenExecutable;
	@Parameter(property = "intino.skipAccessorPackage", defaultValue = "false")
	private boolean skipAccessorPackage;

	@Override public void execute() throws MojoExecutionException {
		exportAccessors(false);
	}

	protected final void exportAccessors(boolean deploy) throws MojoExecutionException {
		var model = session.getCurrentProject().getModel();
		if ("pom".equals(session.getCurrentProject().getPackaging())) {
			getLog().info("Omitiendo accessors en el POM agregador"); return;
		}
		if (skipKonos()) return;
		if (deploy && (model.getDistributionManagement() == null ||
			(model.getDistributionManagement().getRepository() == null && model.getDistributionManagement().getSnapshotRepository() == null)))
			throw new MojoExecutionException("Configure distributionManagement in the server POM before releasing accessors");
		Path arguments = execute("Export");
		if (!deploy && skipAccessorPackage) { getLog().info("Empaquetado de accessors omitido por configuración"); return; }
		var poms = AccessorPackager.findPoms(arguments);
		if (poms.isEmpty()) getLog().info("Konos no ha generado proyectos de accessors para empaquetar");
		for (Path pom : poms) AccessorPackager.configureRepositories(pom, model, deploy);
		for (Path pom : poms) {
			getLog().info((deploy ? "Distribuyendo accessor: " : "Empaquetando accessor: ") + pom.getParent());
			ToolRunner.runCommand(AccessorPackager.command(mavenExecutable, pom, session.getRequest(), deploy), pom.getParent());
			getLog().info(deploy ? "Accessor distribuido: " + pom.getParent() : "Accessor empaquetado. Consulte los JAR en el directorio de build de " + pom.getParent());
		}
	}
}
