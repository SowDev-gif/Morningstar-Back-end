# MORNINGSTAR EVENTS — Back-end

API REST **Spring Boot 3 (Java 17) + PostgreSQL** : billetterie en ligne multi-organisateurs, billets 100 % numériques (QR code), validation des événements par un super utilisateur, connexion Google.

## Démarrage rapide

```bash
docker compose up -d                      # PostgreSQL sur :5432 (base "morningstar")

export GOOGLE_CLIENT_ID="xxxx.apps.googleusercontent.com"   # ID client OAuth Web (Google Cloud Console)
export ADMIN_EMAILS="ton.email@gmail.com"                   # super utilisateur(s), séparés par des virgules
export ADMIN_PASSWORD="choisis-un-mot-de-passe-solide"      # optionnel : connexion email + mot de passe du super utilisateur
export JWT_SECRET="une-longue-chaine-aleatoire-d-au-moins-32-caracteres"
export TICKET_SECRET="une-autre-chaine-aleatoire"
export PAYMENT_MOCK_ENABLED=true                            # DEV uniquement : paiement simulé

mvn spring-boot:run
```

Swagger UI : <http://localhost:8080/swagger-ui.html> — Santé : `/actuator/health`

Variables optionnelles : `DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ORIGINS`, `UPLOAD_DIR`, `SPRING_MAIL_HOST/PORT/USERNAME/PASSWORD` (sans mail configuré, les emails sont écrits dans les logs), `WAVE_WEBHOOK_SECRET`, `ORANGE_WEBHOOK_SECRET`, `CARD_WEBHOOK_SECRET`.

## Rôles

| Rôle | Comment on l'obtient |
|---|---|
| `CLIENT` | Par défaut à la première connexion Google |
| `ORGANISATEUR` | `POST /api/me/organizer` |
| `ADMIN` (super utilisateur) | Email listé dans `ADMIN_EMAILS` (promu automatiquement à la connexion Google) ou `PUT /api/admin/users/{id}/role` |

## Flux principal

1. **Connexion / inscription** : le front obtient un *ID token* Google (Google Identity Services) → `POST /api/auth/google {"idToken": "..."}` → reçoit un JWT (`Authorization: Bearer ...`).
2. **Organisateur** : `POST /api/organizer/events` (statut `PENDING`) puis `POST /api/organizer/events/{id}/ticket-types`.
3. **Super utilisateur** : `GET /api/admin/events?status=PENDING` → `POST /api/admin/events/{id}/approve` ou `/reject {"reason": "..."}`. Un événement modifié après approbation repasse en `PENDING`.
4. **Achat** : `POST /api/orders` (header `Idempotency-Key` conseillé) → places réservées 15 min → paiement → le **webhook** confirme → commande `PAID` → billets générés + email.
5. **Billets** : `GET /api/me/tickets` (contient `code` lisible et `qrPayload`), image QR : `GET /api/tickets/{id}/qr.png`.
6. **Entrée** : `POST /api/scan/validate {"eventId": 1, "code": "<contenu du QR ou code saisi>"}`.

## Contrôle d'accès (scanner + saisie manuelle)

Un seul endpoint accepte les deux modes :

```json
POST /api/scan/validate
{ "eventId": 12, "code": "MSE1.K7QM-2XPA-9TRB.AbCd..." }      // QR scanné
{ "eventId": 12, "code": "k7qm 2xpa 9trb", "method": "MANUAL" } // saisie manuelle de secours
```

Résultats : `VALID_ENTRY`, `ALREADY_USED` (avec l'heure de la première entrée), `WRONG_EVENT`, `CANCELLED`, `INVALID`.
`POST /api/scan/verify` vérifie sans consommer. Historique : `GET /api/organizer/events/{id}/scans`.
La validation est une mise à jour atomique `VALID → USED` : deux scanners simultanés ne peuvent pas accepter le même billet.

## Paiement direct vers l'organisateur (mode principal)

Chaque événement porte le **lien de paiement de l'organisateur** (`paymentLink`, ex. lien Wave / Orange Money) et des consignes (`paymentInstructions`). Il est obligatoire dès qu'un billet payant existe (sinon création du billet et approbation refusées). L'argent va directement à l'organisateur ; **les billets ne sont générés qu'après sa confirmation** :

1. `POST /api/orders` avec `"provider": "DIRECT"` → places réservées, la réponse contient `paymentUrl` (lien de l'organisateur) et `paymentInstructions`.
2. L'acheteur paie, puis `POST /api/orders/{reference}/declare-payment {"transactionRef": "...", "payerPhone": "..."}` → commande `AWAITING_CONFIRMATION` (places gardées 48 h), l'organisateur est averti par email. Une même référence de transaction ne peut pas servir deux commandes.
3. L'organisateur vérifie la réception sur son compte : `GET /api/organizer/pending-payments`, puis `POST /api/organizer/orders/{id}/confirm-payment` (→ `PAID`, billets + email à l'acheteur) ou `/reject-payment {"reason": "..."}` (→ `FAILED`, places libérées). Il ne peut pas confirmer ses propres achats.

Limite importante : un lien de paiement personnel n'offre aucune API pour vérifier automatiquement le paiement, donc la vérification repose sur l'organisateur (référence de transaction + confirmation). La commission de la plateforme est calculée et enregistrée (`commissionAmount`) mais ne peut pas être prélevée automatiquement puisque l'argent ne transite pas par Morningstar : à réclamer aux organisateurs ou à prélever via un compte marchand.

## Paiements automatiques (optionnel, webhooks)

- Un paiement n'est **jamais** confirmé depuis le navigateur : seul `POST /api/payments/webhook/{wave|orange-money|card}` (signature HMAC-SHA256 dans `X-Signature`, montant vérifié, idempotent) fait passer une commande à `PAID`.
- Commission : `app.commission-percent` (10 % par défaut), modifiable par événement : `PUT /api/admin/events/{id}/commission`.
- **À finir** : l'appel réel aux API Wave / Orange Money / carte (création de la session de paiement) se branche dans `payment/Gateways.java` (`initiate`, marqué TODO) avec vos identifiants marchands ; adaptez aussi le format JSON du webhook dans `PaymentService.handleWebhook`.
- En développement : `PAYMENT_MOCK_ENABLED=true`, commande avec `"provider": "MOCK"`, puis `POST /api/dev/payments/{reference}/confirm`.

## Endpoints

| Zone | Endpoints |
|---|---|
| Public | `GET /api/events` (filtres `category, city, q, from, to, maxPrice, page, size`), `/api/events/{id}`, `/api/events/popular`, `/api/events/recommended`, `/api/organizers/popular`, `/api/categories` |
| Client | `GET /api/me`, `POST /api/me/organizer`, `GET /api/me/tickets`, `POST/GET /api/orders`, `GET /api/orders/{ref}`, `GET /api/tickets/{id}`, `/qr.png`, `POST /api/events/{id}/report` |
| Organisateur | `/api/organizer/events` (CRUD, `/publish`, `/unpublish`), `/ticket-types`, `/dashboard`, `/events/{id}/stats`, `/orders`, `/attendees`, `/scans`, `POST /api/files` (images) |
| Scanner | `POST /api/scan/verify`, `POST /api/scan/validate` |
| Admin | `/api/admin/stats`, `/users`, `/events`, `/transactions`, `/orders/{id}/refund`, `/reports` |

## Sécurité

JWT sans session, rôles relus en base à chaque requête (un compte suspendu est bloqué immédiatement), validation des entrées, réservation de stock atomique (pas de survente), commandes idempotentes, QR signés (HMAC) + codes aléatoires de 60 bits, upload limité à PNG/JPEG/WEBP détectés par signature, expiration automatique des commandes non payées.

## Limites actuelles / suite logique

- `ddl-auto=update` pour démarrer vite : passer à Flyway + `validate` en production.
- Intégrations Wave / Orange Money / carte à finaliser (voir ci-dessus). Les remboursements marquent la commande et annulent les billets ; le reversement d'argent se fait chez le prestataire.
- Pas encore de limitation de débit (rate limiting) sur `/api/scan/*` et `/api/auth/*`, ni de tests automatisés.
- Le rendu PDF/PNG du billet personnalisé relève du front (éditeur) : le back stocke le design (`designJson`) et fournit code + QR.

## Super utilisateur : connexion par mot de passe

En plus de Google, un email listé dans `ADMIN_EMAILS` peut se connecter avec `POST /api/auth/admin-login {"email","password"}` si `ADMIN_PASSWORD` est défini (variable d'environnement, jamais dans le code). 5 échecs verrouillent l'email 15 minutes.

## Contenu du QR code

Chaque billet reçoit un QR code unique, lisible par n'importe quel lecteur :

```
MORNINGSTAR EVENTS
Billet: K7QM-2XPA-9TRB
Nom: Aminata Diop
Evenement: Nuit des Etoiles
Categorie: VIP
Verif: <signature HMAC>
```

Le serveur ne se fie qu'au code et à la signature (le nom est là pour le confort du contrôleur) ; aucun email ni téléphone n'y figure. Le billet est dessiné par l'organisateur à l'extérieur de l'application : le front importe son image (`POST /api/files`) et y place ce QR code (design stocké dans `designJson`).
