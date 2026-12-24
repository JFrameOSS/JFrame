package io.github.jframe.util;

import io.github.jframe.exception.core.ResourceNotFoundException;
import io.github.support.UnitTest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.Resource;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link ResourceLoaderUtil}.
 */
@DisplayName("Utility - ResourceLoaderUtil")
class ResourceLoaderUtilTest extends UnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        {
            "resource-loader/web-resources/message.txt, folder name",
            "resource-loader/resources-list.txt, file name",
            "resource-loader/resources/message.txt, whole folder",
            "resource-loader/file/resources, file named resources"
        }
    )
    @DisplayName("Should load resource when its classpath path contains the word resources")
    void shouldLoadResourceWhenClasspathPathContainsResources(final String path, final String expectedContent) throws IOException {
        // Given: A classpath path with "resources" in a folder or file name

        // When: Loading it as resource, as text and as file
        final Resource resource = ResourceLoaderUtil.getResource(path);
        final String text = ResourceLoaderUtil.getResourceAsString(path);
        final String fileContent = Files.readString(ResourceLoaderUtil.getResourceFile(path).toPath());

        // Then: Each returns the addressed file
        assertThat(resource.getContentAsString(UTF_8), is(equalTo(expectedContent)));
        assertThat(text, is(equalTo(expectedContent)));
        assertThat(fileContent, is(equalTo(expectedContent)));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        {
            "src/main/resources/resource-loader/plain.txt, plain",
            "src/main/resources/resource-loader/web-resources/message.txt, folder name",
            "src/main/resources/resource-loader/resources-list.txt, file name",
            "src/main/resources/resource-loader/resources/message.txt, whole folder",
            "web-resources/src/main/resources/resource-loader/plain.txt, plain"
        }
    )
    @DisplayName("Should strip up to the resources folder when given a source-tree path")
    void shouldStripUpToResourcesFolderWhenGivenSourceTreePath(final String path, final String expectedContent) {
        // Given: A source-tree path that is not itself on the classpath

        // When: Loading it as text
        final String text = ResourceLoaderUtil.getResourceAsString(path);

        // Then: The part after the whole resources folder is resolved
        assertThat(text, is(equalTo(expectedContent)));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = {
            "resource-loader/missing.txt",
            "src/main/resources/resource-loader/missing.txt",
            "resources",
            "resources/",
            "src/main/resources",
            "src/main/resources/"
        }
    )
    @DisplayName("Should throw resource not found when the path addresses no resource")
    void shouldThrowResourceNotFoundWhenPathAddressesNoResource(final String path) {
        // Given: A path that is missing, or has nothing after the resources folder

        // When & Then: Loading it throws the resource-not-found exception
        assertThrows(ResourceNotFoundException.class, () -> ResourceLoaderUtil.getResource(path));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = {
            "resource-loader/resources",
            "resource-loader/resources/"
        }
    )
    @DisplayName("Should return the folder when a classpath folder is itself named resources")
    void shouldReturnFolderWhenClasspathFolderIsNamedResources(final String path) throws IOException {
        // Given: A classpath folder named "resources"

        // When: Loading it as resource
        final Resource resource = ResourceLoaderUtil.getResource(path);

        // Then: That folder is returned, not the classpath root
        assertThat(resource.getURL().getPath(), endsWith(path));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(
        strings = {
            "",
            "/",
            "classpath:"
        }
    )
    @DisplayName("Should return the classpath root when the path addresses it directly")
    void shouldReturnClasspathRootWhenPathAddressesItDirectly(final String path) throws IOException {
        // Given: A path that addresses the classpath root

        // When: Loading it as resource
        final Resource resource = ResourceLoaderUtil.getResource(path);

        // Then: The classpath root is returned
        assertThat(resource.getURL(), is(equalTo(Thread.currentThread().getContextClassLoader().getResource(""))));
    }

    @Nested
    @DisplayName("Resource inside a jar")
    class JarResource {

        private static final String JAR_ENTRY = "jar-loader/resources/message.txt";
        private static final String JAR_CONTENT = "from jar";

        @TempDir
        private Path tempDir;

        private ClassLoader originalClassLoader;
        private URLClassLoader jarClassLoader;

        @BeforeEach
        void useJarClassLoader() throws IOException {
            final Path jar = aJarWithEntry(tempDir.resolve("test.jar"));
            originalClassLoader = Thread.currentThread().getContextClassLoader();
            jarClassLoader = new URLClassLoader(
                new URL[] {
                    jar.toUri().toURL()
                },
                originalClassLoader
            );
            Thread.currentThread().setContextClassLoader(jarClassLoader);
        }

        @AfterEach
        void restoreClassLoader() throws IOException {
            Thread.currentThread().setContextClassLoader(originalClassLoader);
            jarClassLoader.close();
        }

        @Test
        @DisplayName("Should return resource and text when a jar entry path contains resources")
        void shouldReturnResourceAndTextWhenJarEntryPathContainsResources() throws IOException {
            // Given: A jar on the classpath holding the entry

            // When: Loading the entry as resource and as text
            final Resource resource = ResourceLoaderUtil.getResource(JAR_ENTRY);
            final String text = ResourceLoaderUtil.getResourceAsString(JAR_ENTRY);

            // Then: Both return the jar entry
            assertThat(resource.getURL().getProtocol(), is(equalTo("jar")));
            assertThat(resource.getContentAsString(UTF_8), is(equalTo(JAR_CONTENT)));
            assertThat(text, is(equalTo(JAR_CONTENT)));
        }

        @Test
        @DisplayName("Should throw resource not found when a jar entry is loaded as file")
        void shouldThrowResourceNotFoundWhenJarEntryIsLoadedAsFile() {
            // Given: A jar on the classpath holding the entry

            // When & Then: Loading the entry as file throws the resource-not-found exception
            assertThrows(ResourceNotFoundException.class, () -> ResourceLoaderUtil.getResourceFile(JAR_ENTRY));
        }

        private static Path aJarWithEntry(final Path jar) throws IOException {
            try (OutputStream output = Files.newOutputStream(jar); JarOutputStream jarOutput = new JarOutputStream(output)) {
                jarOutput.putNextEntry(new JarEntry(JAR_ENTRY));
                jarOutput.write(JAR_CONTENT.getBytes(UTF_8));
                jarOutput.closeEntry();
            }
            return jar;
        }
    }
}
