package com.eqima.cashless.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${app.cors.allowed-origins:*}")
    private String[] allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityErrorHandlers errors) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
    
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/error").permitAll()
                .requestMatchers("/api/cash-points/register").hasRole("api-client")

                // API cashpoint : login, crédit restant, consommation
                .requestMatchers(HttpMethod.GET, "/cashpoint/existenceVerifying").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.GET, "/transaction/credit/credit_left").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.POST, "/transaction/credit/credit_decrease",
                                                "/transaction/credit/credit_decrease/{operateur}"
                ).hasAnyRole("api-client", "admin")

                // Toutes les API s'appellent avec le token Keycloak du client (rôle api-client) : pas de token par utilisateur
                .requestMatchers(HttpMethod.GET, "/api/cash-points/{id}").hasAnyRole("api-client", "admin")

                // Admin uniquement : liste, modification et suppression de n'importe quel compte
                .requestMatchers(HttpMethod.GET, "/api/cash-points").hasRole("admin")
                .requestMatchers(HttpMethod.PUT, "/api/cash-points/{id}").hasRole("admin")
                .requestMatchers(HttpMethod.DELETE, "/api/cash-points/{id}").hasRole("admin")
                .requestMatchers(HttpMethod.POST, "/api/credits/achat").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.GET, "/api/credits/prix").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.POST, "/api/cashpoints/{idCashpoint}/credit/recalcul").hasRole("admin")
                .requestMatchers(HttpMethod.GET, "/api/transactions-crediteo/{id}").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.GET, "/api/transactions-crediteo").hasAnyRole("api-client", "admin")

                // Tarifs par opérateur : liste des actifs pour tout CashPoint connecté, gestion réservée à l'admin
                .requestMatchers(HttpMethod.GET, "/api/tarifs-crediteo").hasAnyRole("api-client", "admin")
                .requestMatchers("/api/tarifs-crediteo/**").hasRole("admin")

                // Lecture selon le rôle Keycloak (compte connecté dans la console) :
                //   eqima : tout | jirama : facture + recharge | loowatt : Loowatt | aro : tableau de bord (Aro)
                .requestMatchers(HttpMethod.GET, "/api/paiements-facture/**", "/api/paiements-recharge/**")
                        .hasAnyRole("admin", "eqima", "jirama")
                .requestMatchers(HttpMethod.GET, "/api/paiements-loowatt/**")
                        .hasAnyRole("admin", "eqima", "loowatt")
                // Pages « Assurance » (Auto Moto, Voyazera) : données de l'API externe Aro
                // Pages « Gestion Kréditéo » (Achat Kredit, Achat en détail) : API cashless, réservées à admin et eqima
                .requestMatchers(HttpMethod.GET, "/api/kredit/**").hasAnyRole("admin", "eqima")
                // Section « Factures JIRAMA » (API cashless /api/paiement_facture/...) : admin, eqima et jirama
                .requestMatchers(HttpMethod.GET, "/api/jirama/**").hasAnyRole("admin", "eqima", "jirama")
                // Sections « Agences et Cashpoints » et « Code de recharges » (lecture seule) : admin, eqima et jirama
                .requestMatchers(HttpMethod.GET, "/api/agences/**", "/api/recharges/**").hasAnyRole("admin", "eqima", "jirama")
                .requestMatchers(HttpMethod.GET, "/api/aro/voyazera-pro/diagnostic").hasAnyRole("admin", "eqima")
                .requestMatchers(HttpMethod.GET, "/api/aro/**").hasAnyRole("admin", "eqima", "aro")
                // Graphiques de la semaine et historique annuel : réservés au seul rôle eqima (à placer avant la règle générale du dashboard)
                .requestMatchers(HttpMethod.GET, "/api/dashboard/semaine", "/api/dashboard/historique-annuel").hasRole("eqima")
                .requestMatchers(HttpMethod.GET, "/api/dashboard/**")
                        .hasAnyRole("admin", "eqima", "jirama", "aro", "loowatt")

                // Page « Reste du Kredit » : rôle eqima uniquement (admin aussi)
                .requestMatchers(HttpMethod.GET, "/api/credits/reste").hasAnyRole("admin", "eqima")

                // Création, modification, suppression des paiements : ADMIN uniquement (token admin, par exemple dans Bruno)
                // Mises à jour du mobile (une API par attribut + une pour l'état) : api-client ou admin. À placer avant les règles admin.
                .requestMatchers(HttpMethod.PUT,
                        "/api/paiements-facture/*/ref-transaction", "/api/paiements-facture/*/ref-facture", "/api/paiements-facture/*/etat",
                        "/api/paiements-recharge/*/ref-transaction", "/api/paiements-recharge/*/etat", "/api/paiements-recharge/numero-recu-jirama",
                        "/api/paiements-loowatt/*/ref-transaction", "/api/paiements-loowatt/*/numero-recu", "/api/paiements-loowatt/*/etat").hasAnyRole("api-client", "admin")
                .requestMatchers(HttpMethod.POST, "/api/paiements-facture/**", "/api/paiements-recharge/**", "/api/paiements-loowatt/**").hasRole("admin")
                .requestMatchers(HttpMethod.PUT, "/api/paiements-facture/**", "/api/paiements-recharge/**", "/api/paiements-loowatt/**").hasRole("admin")
                .requestMatchers(HttpMethod.DELETE, "/api/paiements-facture/**", "/api/paiements-recharge/**", "/api/paiements-loowatt/**").hasRole("admin")

                // WebSocket des paiements (mises à jour en direct) : poignée de main ouverte.
                // Les messages ne contiennent que l'action et l'id ; les données se rechargent via l'API.
                .requestMatchers("/ws/**").permitAll()

                .anyRequest().hasAnyRole("api-client", "admin")
            )
            .exceptionHandling(e -> e
                .authenticationEntryPoint(errors)
                .accessDeniedHandler(errors))
            .oauth2ResourceServer(oauth2 -> oauth2
                .authenticationEntryPoint(errors)
                .accessDeniedHandler(errors)
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    /** Claim Keycloak qui liste les groupes de l'utilisateur (mapper « Group Membership », ajouté au token d'accès). */
    private static final String CLAIM_GROUPES = "user_groups";

    /**
     * Groupes Keycloak reconnus par la console, et le rôle que chacun donne (les règles ci-dessus restent écrites avec hasRole).
     * Les autres groupes (Loowatt, Cashpoint, CNaPS…) n'ouvrent aucun accès pour l'instant : on les ajoute ici, un par un, plus tard.
     * Cette liste est la même que dans le frontend (src/lib/auth.js).
     */
    private static final Map<String, String> ROLE_PAR_GROUPE = Map.of(
            "EQIMA", "eqima",
            "JIRAMA", "jirama",
            "ARO", "aro");

    /**
     * Transforme les scopes, les groupes Keycloak (user_groups) et les rôles realm (realm_access.roles) en authorities Spring.
     *
     *   - groupe « EQIMA »  -> GROUP_EQIMA et, s'il est reconnu (ROLE_PAR_GROUPE), ROLE_eqima ;
     *   - « /EQIMA » (chemin complet) est accepté ; pour « /EQIMA/Tana », chaque niveau compte : EQIMA (le groupe parent) et TANA ;
     *   - rôles realm : lus comme avant, pour les comptes machine (api-client), admin et le Keycloak de développement.
     */
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
            Object realmAccess = jwt.getClaim("realm_access");
            if (realmAccess instanceof Map<?, ?> map && map.get("roles") instanceof Collection<?> roles) {
                roles.forEach(r -> authorities.add(new SimpleGrantedAuthority("ROLE_" + String.valueOf(r).toLowerCase())));   // rôles en minuscules : « Aro » = « aro »
            }
            if (jwt.getClaim(CLAIM_GROUPES) instanceof Collection<?> groupes) {
                for (Object groupe : groupes) {
                    for (String niveau : String.valueOf(groupe).split("/")) {
                        String nom = niveau.trim().toUpperCase(Locale.ROOT);
                        if (nom.isEmpty()) {
                            continue;
                        }
                        authorities.add(new SimpleGrantedAuthority("GROUP_" + nom));
                        String role = ROLE_PAR_GROUPE.get(nom);
                        if (role != null) {
                            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
                        }
                    }
                }
            }
            return authorities;
        });
        return converter;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(Arrays.asList(allowedOrigins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setExposedHeaders(List.of("X-Access-Token", "X-Refresh-Token", "X-Expires-In"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}