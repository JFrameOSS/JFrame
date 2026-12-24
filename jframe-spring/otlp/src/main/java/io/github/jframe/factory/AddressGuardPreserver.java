package io.github.jframe.factory;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Consumer;

import org.springframework.web.client.RestClient;

/** Proxies a guarded builder, and every builder and client derived from it, to refuse another request factory. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@SuppressWarnings("PMD.CompareObjectsWithEquals")
final class AddressGuardPreserver implements InvocationHandler {

    private final Object delegate;

    /** Returns a view of the builder that keeps its request factory. */
    static RestClient.Builder preserve(final RestClient.Builder builder) {
        return proxy(RestClient.Builder.class, builder);
    }

    @Override
    public Object invoke(final Object proxy, final Method method, final Object[] arguments) throws Throwable {
        return switch (method.getName()) {
            case "requestFactory" -> throw new IllegalStateException(
                "Replacing the request factory would remove the address guard; use the builder(...) overload without a guard instead"
            );
            case "apply" -> applyTo((RestClient.Builder) proxy, arguments[0]);
            case "equals" -> proxy == arguments[0];
            default -> preserveResult(proxy, invokeDelegate(method, arguments));
        };
    }

    /** Spring's own {@code apply} would pass the unprotected delegate to the consumer. */
    @SuppressWarnings("unchecked")
    private static RestClient.Builder applyTo(final RestClient.Builder builder, final Object consumer) {
        ((Consumer<RestClient.Builder>) consumer).accept(builder);
        return builder;
    }

    private Object invokeDelegate(final Method method, final Object... arguments) throws Throwable {
        try {
            return method.invoke(delegate, arguments);
        } catch (final InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    private Object preserveResult(final Object proxy, final Object result) {
        if (result == delegate) {
            return proxy;
        }
        return switch (result) {
            case final RestClient.Builder builder -> preserve(builder);
            case final RestClient client -> proxy(RestClient.class, client);
            case null, default -> result;
        };
    }

    private static <T> T proxy(final Class<T> type, final T delegate) {
        return type.cast(
            Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {
                    type,
                },
                new AddressGuardPreserver(delegate)
            )
        );
    }
}
