package io.github.jframe.util;

import io.github.jframe.exception.core.ResourceNotFoundException;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.util.FileCopyUtils;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Utility class for loading resources.
 */
@Slf4j
@UtilityClass
@SuppressWarnings("MultipleStringLiterals")
public class ResourceLoaderUtil {

    /** Everything up to and including the first whole {@code resources} folder. */
    private static final Pattern RESOURCES_FOLDER = Pattern.compile("^(?:.*?[/\\\\:])?resources(?:[/\\\\]+|$)");

    /**
     * Get the file from the resource folder via a classloader.
     * Jar entries are not supported, because no file exists on disk.
     *
     * @param path the resource path.
     * @return the resource file.
     */
    public static File getResourceFile(final String path) {
        try {
            final Resource resource = getResource(path);
            final File file = resource.getFile();
            if (!file.exists()) {
                throw new ResourceNotFoundException();
            }
            return file;
        } catch (final IOException exception) {
            log.error("Error while retrieving the resource file.", exception);
            throw new ResourceNotFoundException(exception);
        }
    }

    /**
     * Get the resource as string.
     *
     * @param path the resource path.
     * @return the resource as string.
     */
    public static String getResourceAsString(final String path) {
        final Resource resource = getResource(path);
        try (Reader reader = new InputStreamReader(resource.getInputStream(), UTF_8)) {
            return FileCopyUtils.copyToString(reader);
        } catch (final IOException exception) {
            log.error("Cannot load resource as string.", exception);
            throw new ResourceNotFoundException(exception);
        }
    }

    /**
     * Returns the resource on the classpath.
     * Tries the path as given first, then the part after its first {@code resources} folder.
     *
     * @param path the resource path.
     * @return The resource on the classpath.
     */
    public static Resource getResource(final String path) {
        final String remainder = RESOURCES_FOLDER.matcher(path).replaceFirst("");
        if (remainder.isEmpty() && !path.isEmpty()) {
            throw new ResourceNotFoundException();
        }
        return findResource(path)
            .or(() -> findResource(remainder))
            .orElseThrow(ResourceNotFoundException::new);
    }

    private static Optional<Resource> findResource(final String path) {
        return Optional.of(new DefaultResourceLoader().getResource(path)).filter(Resource::exists);
    }
}
