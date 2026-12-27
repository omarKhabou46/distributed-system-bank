# E-Bank — Système Bancaire Distribué (Microservices & Agent IA)

Application bancaire distribuée (**E-Bank**) basée sur une architecture **microservices** avec **Spring Boot 4**, **Spring Cloud**, **Angular 22**, **Keycloak** (OAuth2 / OIDC) et un **assistant bancaire intelligent** propulsé par **Spring AI**, **Google Gemini**, le protocole **MCP (Model Context Protocol)** et un **bot Telegram**.

---

## Architecture du système

```mermaid
flowchart TB
    User["Utilisateur (Web - Admin & Client)"] --> Angular["Frontend Angular (:4200)"]
    TgUser["Client Telegram"] --> TgBot["Bot Telegram (Long Polling)"]

    Angular -->|"Authentification OIDC / JWT"| Keycloak["Keycloak - bank-realm (:8080)"]
    Keycloak --> KCDB[("PostgreSQL 17 (keycloak-db)")]

    Angular -->|"REST / SSE + Bearer JWT"| Gateway["API Gateway WebFlux - gatway-service (:8058)"]

    Gateway --> Discovery["Discovery Service Eureka - discovery-service (:8761)"]
    Gateway -->|/api/customer-service/**| Customer["Customer Service (:8056 - REST & MCP)"]
    Gateway -->|/api/bank-account-service/**| Bank["Bank Account Service (:8057 - REST & MCP)"]
    Gateway -->|/api/credit-service/**| Credit["Credit Service (:8060 - REST & MCP)"]
    Gateway -->|/api/chat-service/**| Chatbot["Chatbot Service (:8059 - Spring AI & MCP Client)"]

    Bank -->|"OpenFeign + Resilience4j (+ Propagation JWT)"| Customer
    TgBot --> Chatbot
    Chatbot -->|"LLM (Google Gemini)"| Gemini["Google GenAI API"]
    Chatbot -->|"OAuth2 Client Credentials"| Keycloak
    Chatbot -->|"MCP Streamable HTTP (/mcp)"| Customer
    Chatbot -->|"MCP Streamable HTTP (/mcp)"| Bank
    Chatbot -->|"MCP Streamable HTTP (/mcp)"| Credit

    Customer --> H2C[("H2 In-Memory (customer-db)")]
    Bank --> H2B[("H2 In-Memory (account-db)")]
    Credit --> H2Cr[("H2 In-Memory (credit-db)")]
    Chatbot --> H2Bot[("H2 Fichier (./data/chatbot-db)")]
```

---

## Services et ports

| Service | Dossier | Nom Eureka | Port | Base de données | Rôle principal |
| :--- | :--- | :--- | :---: | :--- | :--- |
| **Discovery Service** | `discovery-service/` | `discovery-service` | `8761` | — | Registre de services Netflix Eureka |
| **API Gateway** | `gatway-service/` | `gateway-service` | `8058` | — | Point d'entrée unique, routage dynamique, CORS et sécurité OAuth2 |
| **Customer Service** | `customer-service/` | `customer-service` | `8056` | H2 (`customer-db`) | Gestion des clients + serveur MCP (`/mcp`) |
| **Bank Account Service** | `bank-service/` | `bank-account-service` | `8057` | H2 (`account-db`) | Gestion des comptes bancaires + OpenFeign/Resilience4j + serveur MCP (`/mcp`) |
| **Credit Service** | `credit-service/` | `credit-service` | `8060` | H2 (`credit-db`) | Gestion des demandes de crédit + serveur MCP (`/mcp`) |
| **Chatbot Service** | `chatbot-service/` | `chatbot-service` | `8059` | H2 (`./data/chatbot-db`) | Assistant IA (Gemini), client MCP, streaming SSE et bot Telegram |
| **Keycloak** | `compose.yml` | — | `8080` | PostgreSQL 17 | Fournisseur d'identité (realm `bank-realm`) et gestion des rôles |
| **Frontend Angular** | `angular-front/` | — | `4200` | — | Interface web RBAC (espace `ADMIN` et espace `CLIENT`) |

---

## Stack technique

### Backend & Microservices
- **Java 21** & **Maven**
- **Spring Boot 4.1.1** (`4.2.1` pour `credit-service`)
- **Spring Cloud** (`2025.1.3` / `2026.0.1`) : Eureka Server & Client, Spring Cloud Gateway (WebFlux), OpenFeign
- **Resilience4j** : Circuit Breaker avec fallback sur la communication inter-services (`bank-service` -> `customer-service`)
- **Spring Data JPA** & **H2 Database** (persistance fichier pour `chatbot-service`, en mémoire pour les autres services)
- **MapStruct**, **Lombok**, **Springdoc OpenAPI (Swagger UI)**, **Spring Boot Actuator**

### Intelligence Artificielle & Messagerie
- **Spring AI** (`2.0.1` / `2.1.1`)
- **Google Gemini** (`spring-ai-starter-model-google-genai`)
- **Model Context Protocol (MCP)** : serveurs MCP Streamable HTTP (`spring-ai-starter-mcp-server-webmvc`) et client MCP synchrone (`spring-ai-starter-mcp-client`)
- **Telegram Bots API** (`telegrambots-spring-boot-starter`)

### Sécurité
- **Keycloak** + **PostgreSQL 17** (déployés via Docker Compose)
- **Spring Security OAuth2 Resource Server (JWT)** sur la Gateway et l'ensemble des microservices métier
- **Contrôle d'accès par rôles (RBAC)** : `ADMIN` et `CLIENT`
- **Propagation JWT** sur les appels OpenFeign (`JwtFeignInterceptor`) et les appels MCP (`McpClientConfig`), ainsi que délégation sécurisée via **OAuth2 Client Credentials** pour les utilisateurs Telegram liés

### Frontend
- **Angular 22**, **TypeScript**, **RxJS**
- **Bootstrap 5** & **Bootstrap Icons**
- **Keycloak Angular** (`keycloak-angular`, `keycloak-js`) avec guards (`authGuard`, `roleGuard`) et intercepteur HTTP Bearer
- **ngx-markdown** & **KaTeX** pour le rendu enrichi des réponses de l'assistant IA

---

## Fonctionnalités principales

### 1. Gestion des clients (`customer-service`)
- Création, consultation de tous les clients et recherche par identifiant.
- Exposition des opérations métier en tant qu'outils MCP pour l'assistant IA.

### 2. Gestion des comptes bancaires (`bank-service`)
- Création et consultation de comptes bancaires de type `CURRENT_ACCOUNT` (compte courant) et `SAVING_ACCOUNT` (compte épargne).
- Enrichissement des comptes avec les informations client via **OpenFeign**, protégé par un **Circuit Breaker Resilience4j** et avec propagation automatique du jeton JWT.
- Exposition des opérations comptes en tant qu'outils MCP.

### 3. Gestion des demandes de crédit (`credit-service`)
- Soumission d'une demande de crédit par un `CLIENT` (montant, durée en mois, motif), associée automatiquement à son email extrait du JWT.
- Consultation par le client de ses propres demandes.
- Consultation globale, recherche par référence et prise de décision (`PENDING` -> `ACCEPTED` / `REJECTED`) par un `ADMIN`.
- Exposition d'outils MCP sécurisés permettant la création et le suivi des demandes de crédit du client authentifié.

### 4. Assistant IA & Protocole MCP (`chatbot-service`)
- **Chat Admin (Web)** : chat synchrone et en **streaming SSE** (`text/event-stream`) avec mémoire conversationnelle (`ChatMemory`) et appel dynamique des outils MCP des 3 microservices métier.
- **Bot Telegram sécurisé (Client)** :
  - Génération depuis l'espace client Angular d'un **lien d'association temporaire à usage unique** (TTL configurable, 5 minutes par défaut).
  - Association via `/start <code>` dans Telegram.
  - Les clients non liés accèdent à un mode d'aide général sans accès aux données bancaires.
  - Les clients liés accèdent à leurs informations bancaires et crédits via un jeton technique Keycloak (OAuth2 Client Credentials) et des en-têtes d'identité déléguée (`X-Delegated-User-Sub`, `X-Delegated-User-Email`, `X-Auth-Channel: TELEGRAM`).
  - Possibilité de consulter le statut d'association et de dissocier son compte Telegram à tout moment.

### 5. Interface Web Angular (`angular-front`)
- Authentification SSO via Keycloak (`bank-realm` / `bank-client`).
- **Espace Administrateur (`/admin`)** : gestion des clients, gestion des comptes, validation/rejet des demandes de crédit et interface de chat avec l'agent IA (`/admin/botUi`).
- **Espace Client (`/client`)** : consultation des comptes, création et suivi des demandes de crédit, et association du compte Telegram (`/client/telegram`).

---

## Outils MCP exposés

Chaque microservice métier expose un serveur MCP Streamable HTTP sur `/mcp` consommé par `chatbot-service` :

| Service | Endpoint MCP | Outils exposés (`@McpTool`) |
| :--- | :--- | :--- |
| **Customer Service** | `http://localhost:8056/mcp` | `createCustomer`, `findAllCustomer`, `findCustomerById` |
| **Bank Account Service** | `http://localhost:8057/mcp` | `createBankAccount`, `getAllBankAccounts`, `getBankAccountId` |
| **Credit Service** | `http://localhost:8060/mcp` | `createCreditRequest`, `getMyCreditRequests` |

---

## Principaux endpoints API (via API Gateway)

URL de base : `http://localhost:8058`

| Service | Méthode | Endpoint | Accès / Rôle | Description |
| :--- | :---: | :--- | :--- | :--- |
| **Customer** | `GET` | `/api/customer-service/public/customers` | Public | Liste tous les clients |
| **Customer** | `GET` | `/api/customer-service/customer/{id}` | Authentifié | Récupère un client par ID |
| **Customer** | `POST` | `/api/customer-service` | Authentifié | Crée un client |
| **Customer** | `GET` | `/api/customer-service/profile` | `CLIENT` | Profil client |
| **Bank Account** | `GET` | `/api/bank-account-service/public/accounts` | Public | Liste tous les comptes bancaires |
| **Bank Account** | `GET` | `/api/bank-account-service/account/{id}` | Authentifié | Récupère un compte par ID |
| **Bank Account** | `POST` | `/api/bank-account-service` | Authentifié | Crée un compte bancaire |
| **Credit** | `POST` | `/api/credit-service` | `CLIENT` | Crée une demande de crédit |
| **Credit** | `GET` | `/api/credit-service/my-requests` | `CLIENT` | Liste les demandes du client connecté |
| **Credit** | `GET` | `/api/credit-service` | `ADMIN` | Liste toutes les demandes de crédit |
| **Credit** | `GET` | `/api/credit-service/{reference}` | `ADMIN` | Récupère une demande par référence |
| **Credit** | `PATCH` | `/api/credit-service/{reference}/decision` | `ADMIN` | Accepte ou rejette une demande |
| **Chatbot (Admin)** | `GET` | `/api/chat-service/admin/chat` | `ADMIN` | Chat synchrone (`message`, `conversationId`) |
| **Chatbot (Admin)** | `GET` | `/api/chat-service/admin/chatStream` | `ADMIN` | Chat en streaming SSE (`message`, `conversationId`) |
| **Telegram (Client)** | `POST` | `/api/chat-service/telegram/link` | `CLIENT` | Génère un lien d'association Telegram temporaire |
| **Telegram (Client)** | `GET` | `/api/chat-service/telegram/link/status` | `CLIENT` | Vérifie le statut de liaison Telegram |
| **Telegram (Client)** | `DELETE` | `/api/chat-service/telegram/link` | `CLIENT` | Dissocie le compte Telegram |

---

## Structure du projet

```text
distributed-system-bank/
├── compose.yml              # Infrastructure Docker (Keycloak + PostgreSQL 17)
├── discovery-service/       # Serveur Netflix Eureka (:8761)
├── gatway-service/          # Spring Cloud Gateway WebFlux + Sécurité OAuth2 (:8058)
├── customer-service/        # Microservice Clients + Serveur MCP (:8056)
├── bank-service/            # Microservice Comptes Bancaires + Feign + MCP (:8057)
├── credit-service/          # Microservice Crédits + Serveur MCP (:8060)
├── chatbot-service/         # Agent IA (Gemini) + Client MCP + Bot Telegram (:8059)
├── angular-front/           # Application Web Angular 22 (:4200)
└── data/                    # Base H2 persistée pour les associations Telegram
```

---

## Prérequis

- **Java 21** (JDK 21)
- **Maven 3.9+** (ou les wrappers `./mvnw` fournis dans chaque service)
- **Node.js 20+** & **npm 10+**
- **Docker** & **Docker Compose**
- Une clé API **Google Gemini** (`GEMINI_API_KEY`)
- *(Optionnel)* Un token de bot **Telegram** (`TELEGRAM_TOKEN`) pour activer le bot Telegram

---

## Installation et démarrage

### 1. Démarrer Keycloak et PostgreSQL

Depuis la racine du projet :

```bash
docker compose up -d
```

Keycloak est accessible sur `http://localhost:8080` (identifiants admin par défaut : `admin` / `admin`).

Configurer dans Keycloak :
- **Realm** : `bank-realm`
- **Rôles du realm** : `ADMIN`, `CLIENT`
- **Client Frontend** : `bank-client` (client public avec PKCE, redirect URI `http://localhost:4200/*`, web origins `http://localhost:4200`)
- **Client Technique (Telegram -> MCP)** : `chatbot-service` (client confidentiel avec **Service accounts roles** activé pour le flux *OAuth2 Client Credentials*)
- Créer au moins un utilisateur avec le rôle `ADMIN` et un utilisateur avec le rôle `CLIENT` (avec adresse email renseignée).

### 2. Configurer les variables d'environnement (`chatbot-service`)

Avant de lancer `chatbot-service`, exportez les variables nécessaires :

```bash
export GEMINI_API_KEY="<VOTRE_CLE_API_GEMINI>"
export GEMINI_MODEL="gemini-3.5-flash-lite" # valeur par défaut configurable
export CHATBOT_OAUTH2_CLIENT_ID="chatbot-service"
export CHATBOT_OAUTH2_CLIENT_SECRET="<VOTRE_SECRET_CLIENT_KEYCLOAK>"

# Optionnel : pour activer le bot Telegram
export TELEGRAM_TOKEN="<VOTRE_TOKEN_BOT_TELEGRAM>"
```

### 3. Lancer les microservices backend

Respectez l'ordre de démarrage suivant (dans des terminaux séparés) :

1. **Discovery Service (Eureka)** :
   ```bash
   cd discovery-service && ./mvnw spring-boot:run
   ```
2. **API Gateway** :
   ```bash
   cd gatway-service && ./mvnw spring-boot:run
   ```
3. **Microservices métier** (en parallèle) :
   ```bash
   cd customer-service && ./mvnw spring-boot:run
   cd bank-service && ./mvnw spring-boot:run
   cd credit-service && ./mvnw spring-boot:run
   ```
4. **Chatbot Service** (une fois les serveurs MCP démarrés) :
   ```bash
   cd chatbot-service && ./mvnw spring-boot:run
   ```

### 4. Lancer le frontend Angular

```bash
cd angular-front
npm install
npm start
```

L'application est disponible sur `http://localhost:4200`.

---

## URLs utiles

| Ressource | URL |
| :--- | :--- |
| **Application Web (Angular)** | `http://localhost:4200` |
| **API Gateway** | `http://localhost:8058` |
| **Eureka Dashboard** | `http://localhost:8761` |
| **Keycloak Admin Console** | `http://localhost:8080` |
| **Swagger UI (par service)** | `http://localhost:<PORT>/swagger-ui.html` (`8056`, `8057`, `8059`, `8060`) |
| **Console H2 (par service)** | `http://localhost:<PORT>/h2-console` |

---

### images demo
<img width="1851" height="1007" alt="image" src="https://github.com/user-attachments/assets/f4397661-8790-4d4c-9515-00ea047ac881" />

<img width="1851" height="1007" alt="image" src="https://github.com/user-attachments/assets/2309e289-afef-4968-b2a1-58cfdfa1e5cb" />

<img width="1851" height="1007" alt="image" src="https://github.com/user-attachments/assets/f964a1db-5c45-4980-ab5d-2623836d6421" />

<img width="1851" height="1007" alt="image" src="https://github.com/user-attachments/assets/2965e20a-1992-431f-af5d-50b16942c2c2" />


## Contributeurs

Ce projet a été réalisé par :

- **Omar Khabou**
- **Mohamed Lemane**
- **Kich Yassin**
