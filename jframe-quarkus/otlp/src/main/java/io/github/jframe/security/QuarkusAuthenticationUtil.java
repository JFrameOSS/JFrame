package io.github.jframe.security;

import io.quarkus.security.identity.SecurityIdentity;

import java.security.Principal;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * Resolves the authenticated subject from the Quarkus {@link SecurityIdentity}, if Quarkus Security is present.
 */
@ApplicationScoped
public class QuarkusAuthenticationUtil implements AuthenticationResolver {

    @Inject
    private Instance<SecurityIdentity> securityIdentity;

    /**
     * Retrieve the logged-in subject from the Quarkus security context.
     *
     * @return the name of the authenticated subject or a message indicating the authentication status.
     */
    @Override
    @SuppressWarnings("ReturnCount")
    public String getAuthenticatedSubject() {
        if (securityIdentity.isUnsatisfied()) {
            return AuthenticationConstants.ANONYMOUS;
        }

        final SecurityIdentity identity = securityIdentity.get();
        if (identity.isAnonymous()) {
            return AuthenticationConstants.ANONYMOUS;
        }

        final Principal principal = identity.getPrincipal();
        if (principal == null || principal.getName().isBlank()) {
            return AuthenticationConstants.INCOMPLETE;
        }

        return principal.getName();
    }
}
