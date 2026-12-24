/**
 * Maps exceptions to RFC Problem Details responses.
 *
 * <p>{@link io.github.jframe.exception.HttpException} takes its status and error code from an
 * {@link io.github.jframe.exception.ApiError}. Subtypes and
 * {@link io.github.jframe.exception.core.ValidationException} are in {@code io.github.jframe.exception.core}.
 *
 * <p>Add response fields with an {@link io.github.jframe.exception.handler.enricher.ErrorResponseEnricher} bean.
 *
 * @see io.github.jframe.exception.handler.JFrameResponseEntityExceptionHandler
 * @see io.github.jframe.exception.factory.ExceptionResponseFactory
 */
package io.github.jframe.exception;
