package com.morningstar.events.service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.morningstar.events.config.AppProperties;
import com.morningstar.events.domain.Enums.Role;
import com.morningstar.events.domain.User;
import com.morningstar.events.dto.Dtos.AuthResponse;
import com.morningstar.events.dto.Dtos.UserDto;
import com.morningstar.events.dto.Mapper;
import com.morningstar.events.repo.UserRepository;
import com.morningstar.events.security.JwtService;
import com.morningstar.events.web.ApiException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import java.security.GeneralSecurityException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository users;
    private final JwtService jwt;
    private final AppProperties props;
    private final MailService mail;
    private GoogleIdTokenVerifier verifier;
    private final Map<String, long[]> adminAttempts = new ConcurrentHashMap<>(); // [échecs, verrouillé jusqu'à]

    @PostConstruct
    void init() {
        verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(List.of(props.google().clientId() == null ? "" : props.google().clientId()))
                .build();
    }

    /** Inscription ET connexion : le compte est créé au premier passage avec un jeton Google valide. */
    @Transactional
    public AuthResponse loginWithGoogle(String idToken) {
        GoogleIdToken token;
        try {
            token = verifier.verify(idToken);
        } catch (GeneralSecurityException | IOException e) {
            throw ApiException.unauthorized("Impossible de vérifier le jeton Google");
        }
        if (token == null) throw ApiException.unauthorized("Jeton Google invalide");

        GoogleIdToken.Payload p = token.getPayload();
        if (!Boolean.TRUE.equals(p.getEmailVerified())) throw ApiException.unauthorized("Adresse Google non vérifiée");

        String email = p.getEmail().toLowerCase();
        User user = users.findByGoogleSub(p.getSubject()).or(() -> users.findByEmail(email)).orElse(null);
        boolean isNew = user == null;
        if (isNew) {
            user = new User();
            user.setEmail(email);
            user.setRole(Role.CLIENT);
        }
        user.setGoogleSub(p.getSubject());
        user.setFullName((String) p.get("name"));
        user.setPictureUrl((String) p.get("picture"));
        if (props.isAdminEmail(email)) user.setRole(Role.ADMIN); // super utilisateur défini par configuration
        if (!user.isEnabled()) throw ApiException.forbidden("Ce compte est suspendu");
        user = users.save(user);

        if (isNew) {
            mail.send(email, "Bienvenue sur Morningstar Events",
                    "Bonjour " + (user.getFullName() == null ? "" : user.getFullName())
                            + ",\n\nVotre compte Morningstar Events est prêt.\n\nYour Event, Your Vision, Our Platform.");
        }
        return new AuthResponse(jwt.generate(user), Mapper.user(user));
    }

    /**
     * Connexion email + mot de passe réservée au(x) super utilisateur(s) listés dans ADMIN_EMAILS.
     * Le mot de passe vient de la variable d'environnement ADMIN_PASSWORD : il n'est jamais écrit dans le code.
     * 5 échecs verrouillent l'email pendant 15 minutes.
     */
    @Transactional
    public AuthResponse adminLogin(String email, String password) {
        String expected = props.adminPassword();
        if (expected == null || expected.isBlank()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Connexion par mot de passe désactivée");
        }
        String mail = email.trim().toLowerCase();
        if (adminAttempts.size() > 1000) adminAttempts.clear();
        long[] state = adminAttempts.computeIfAbsent(mail, k -> new long[2]);
        synchronized (state) {
            if (state[1] > System.currentTimeMillis()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Trop de tentatives. Réessayez dans quelques minutes.");
            }
            boolean ok = props.isAdminEmail(mail)
                    && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8));
            if (!ok) {
                if (++state[0] >= 5) {
                    state[1] = System.currentTimeMillis() + 15 * 60 * 1000L;
                    state[0] = 0;
                }
                throw ApiException.unauthorized("Identifiants invalides");
            }
            state[0] = 0;
        }
        User user = users.findByEmail(mail).orElseGet(() -> {
            User u = new User();
            u.setEmail(mail);
            u.setFullName("Super utilisateur");
            return u;
        });
        if (!user.isEnabled()) throw ApiException.forbidden("Ce compte est suspendu");
        user.setRole(Role.ADMIN);
        user = users.save(user);
        return new AuthResponse(jwt.generate(user), Mapper.user(user));
    }

    @Transactional
    public UserDto becomeOrganizer(User current, String organizationName) {
        User user = users.findById(current.getId()).orElseThrow(() -> ApiException.notFound("Utilisateur introuvable"));
        if (user.getRole() == Role.CLIENT) user.setRole(Role.ORGANISATEUR);
        user.setOrganizationName(organizationName.trim());
        return Mapper.user(users.save(user));
    }
}
