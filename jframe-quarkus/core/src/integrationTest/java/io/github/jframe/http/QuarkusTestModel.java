package io.github.jframe.http;

import io.quarkus.bootstrap.model.ApplicationModel;
import io.quarkus.bootstrap.model.ApplicationModelBuilder;
import io.quarkus.bootstrap.model.CapabilityContract;
import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.maven.dependency.DependencyFlags;
import io.quarkus.maven.dependency.ResolvedDependencyBuilder;
import io.quarkus.paths.PathList;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/** Builds the Quarkus application model from the module list written by the {@code quarkusTestModel} Gradle task. */
final class QuarkusTestModel {

    private static final String EXTENSION_DESCRIPTOR = "META-INF/quarkus-extension.properties";

    private QuarkusTestModel() {
        // Utility class
    }

    static ApplicationModel load() {
        final ApplicationModelBuilder model = new ApplicationModelBuilder();
        model.setAppArtifact(
            ResolvedDependencyBuilder.newInstance()
                .setGroupId("io.github.jframe.test")
                .setArtifactId("http-test")
                .setVersion("1")
                .setResolvedPaths(PathList.empty())
        );
        try {
            for (final String line : Files.readAllLines(Path.of(System.getProperty("jframe.quarkus-test-model")))) {
                addDependency(model, line.split("\\|"));
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return model.build();
    }

    private static void addDependency(final ApplicationModelBuilder model, final String... module) throws IOException {
        final Path path = Path.of(module[4]);
        final ResolvedDependencyBuilder dependency = ResolvedDependencyBuilder.newInstance()
            .setGroupId(module[1])
            .setArtifactId(module[2])
            .setVersion(module[3])
            .setResolvedPath(path)
            .setFlags(DependencyFlags.DEPLOYMENT_CP);
        if (model.hasDependency(dependency.getKey())) {
            return;
        }
        if ("runtime".equals(module[0])) {
            dependency.setFlags(DependencyFlags.RUNTIME_CP);
            readExtensionDescriptor(model, dependency, path);
        }
        model.addDependency(dependency);
    }

    private static void readExtensionDescriptor(final ApplicationModelBuilder model,
        final ResolvedDependencyBuilder dependency, final Path path) throws IOException {
        try (JarFile jar = new JarFile(path.toFile())) {
            final ZipEntry descriptor = jar.getEntry(EXTENSION_DESCRIPTOR);
            if (descriptor == null) {
                return;
            }
            final Properties properties = new Properties();
            try (InputStream input = jar.getInputStream(descriptor)) {
                properties.load(input);
            }
            final ArtifactKey key = dependency.getKey();
            model.handleExtensionProperties(properties, key);
            final String capabilities = properties.getProperty("provides-capabilities");
            if (capabilities != null) {
                model.addExtensionCapabilities(CapabilityContract.of(key.toGacString(), capabilities, null));
            }
            dependency.setFlags(DependencyFlags.RUNTIME_EXTENSION_ARTIFACT);
        }
    }
}
