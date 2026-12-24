package io.github.jframe.exception.factory;


import io.github.jframe.exception.resource.ErrorResponseResource;

/**
 * Creates the response resource for an exception.
 */
@FunctionalInterface
public interface ExceptionResponseFactory {

    /**
     * Create the response resource.
     *
     * @param throwable the exception
     * @return the error resource
     */
    ErrorResponseResource create(Throwable throwable);
}
