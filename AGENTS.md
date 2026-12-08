# Zyven - Engineering Guide

## Product Vision

Zyven is a voice-first personal assistant. The product must feel sophisticated,
precise, calm, private, and technologically advanced. The approved prototype in
`prototype/` is the visual source of truth for every screen built from now on.

## Technology Baseline

- Java 25 LTS
- Spring Boot 4
- Angular 22 with standalone components and strict TypeScript
- Node.js 24 LTS
- PostgreSQL 18
- Maven 3.9+
- Flyway for every database schema change

Do not downgrade this baseline without documenting a concrete compatibility
reason. Prefer stable releases and latest patches; never use preview dependencies
in production code without explicit approval.

## Repository Layout

- `frontend/`: Angular application
- `backend/`: Spring Boot API and database migrations
- `prototype/`: approved dependency-free visual prototype
- `USO_IA.md`: catálogo vivo dos modelos de IA, limites e integrações do produto

## IA e Modelos

Antes de propor, implementar ou alterar uma integração de IA, leia
`USO_IA.md`. Ele é a fonte do repositório para modelos disponíveis, limites e
usos aprovados, planejados ou em experimentação.

- Escolha o modelo pelo caso de uso e pela cota ativa, não somente pelo nome ou
  pela versão mais recente.
- Nunca exponha chaves, tokens, dados pessoais ou conteúdo sensível em prompts,
  logs, testes, documentação ou no frontend.
- Mantenha credenciais exclusivamente em configuração segura do ambiente; não
  faça commit de segredos.
- Antes de colocar uma integração em produção, registre-a em `USO_IA.md` com
  modelo exato, objetivo, dados enviados, responsável, limites e decisão de
  privacidade/custo pendente ou concluída.
- Ao descobrir alteração de cota ou disponibilidade no painel do provedor,
  atualize a tabela e a data do catálogo no mesmo change set.
- Trate modelos preview como experimentais: isole-os atrás de uma interface de
  integração e não os torne dependência essencial sem aprovação explícita.

## Visual Standard

Every screen must preserve the approved Zyven language:

- Build every new interface mobile first: define the small-screen layout as the
  default, then enhance it for wider viewports. Check real mobile widths before
  delivery, including text wrapping, scrolling, safe areas, and 44px touch targets.
- On phones, keep the viewport at its natural scale and form text at 16px or more
  so focusing a field does not trigger iOS zoom.
- Use shared Zyven controls for dates, selects, file actions, confirmation dialogs,
  and popovers. Native browser dropdowns, date pickers, alert/confirm dialogs,
  and raw file inputs must not be visible in the product UI. Extend the shared
  component when a screen needs a variant; keep keyboard and screen-reader behavior.
- Keep the underlying workspace geometry stable while editing, saving, or showing
  feedback. Menus, drawers, dialogs, and toasts overlay existing content; they do
  not expand matrix rows or shift the page. Refresh data in place without replacing
  the entire screen with a loading state after the first load.
- Open and close cards, drawers, chat, menus, and dialogs with Zyven's established
  beam/scan/fade/blur motion. Respect `prefers-reduced-motion` and avoid instant
  visibility jumps or layout flicker.
- In stage execution, visually enclose each mandatory substep and all of its
  tasks/evidence. Keep loose tasks, schedules, and notes in separate sections.
- On phones, present execution fronts as collapsed sections with large stage
  targets. Open stage execution as an opaque full-screen view. The desktop
  execution matrix remains available at wider widths. A loose demand can be
  created in every applicable front with an explicit option.
- In Implantações, label execution targets as **frentes de execução** in the UI.
  A front may be an organizational unit, a tax domain such as IPTU, or another
  project slice. Stage configuration owns its impact percentage (0–100% of the
  project) and applicability to all or selected fronts. Do not expose impact
  controls in execution. Excluded fronts remain visible but disabled in the
  matrix and do not contribute to progress, pending tasks, or the Agenda.
- Stage execution status is derived from start date, completed work, and open
  blocking tasks. Schedules appear in Agenda and remain separate from delivery
  progress. Keep their time visible in both Agenda and the home summary.
- Implantation history must preserve dated changes to notes, tasks, milestones,
  status inputs, and evidence metadata so Gemini can summarize an arbitrary
  requested period. Readable text from TXT, PDF, DOCX, and ODT evidence is
  available; images need a separate vision/OCR path. Do not claim to know the
  content of an image or a pre-history change that was never recorded.
- Implantation attachments are stored under the private persistent Zyven volume
  with a UUID file key and SHA-256 recorded in PostgreSQL. Keep files immutable;
  a database dump plus the keyed files and manifest must remain sufficient for
  disaster recovery. Run and verify the daily backup before relying on production
  uploads; the Google Drive target must use a dedicated encrypted rclone remote.

- Deep navy and graphite surfaces, cold white text, cyan lighting.
- Magenta only for exceptional status or a restrained secondary accent.
- Sparse composition, technical microcopy, thin borders, ambient blue light.
- The voice waveform remains the persistent core interaction where appropriate.
- The home screen uses a responsive bento grid to surface agenda, training,
  hydration, finances, and notifications. Show live data when available and
  describe missing integrations honestly instead of filling cards with mock data.
- Keep one small Zyven icon at the lower left for voice. Tapping it starts voice
  when inactive and pauses voice when active; animate audio inside the icon.
  Swiping the icon up (or pressing Arrow Up while focused) opens the written chat.
  Keep the attachment control at the right without covering active content.
  Show the conversation as a half-screen sheet on mobile. On phones, start with
  Gemini Live inactive and wait for “Zyven” through browser speech recognition
  where supported; tapping the icon also starts Live. On desktop, authentication
  may start Live and greet Tuco after microphone access is granted. The wake-word
  listener runs only while the app is open and supported. The opening greeting is
  “Estou aqui, senhor.” Saying “bom dia”, “boa tarde”, “boa noite” or “resumo”
  requests a prepared summary of pending
  tasks, notices, training, hydration, and financial review, with missing
  integrations identified honestly.
- Modules open with the established beam, scan, expansion, and staggered reveal.
- Module pages use a consistent workspace: title, sub-tabs, summary metrics,
  dashboard content, recent activity, contextual add button, and modal forms.
- Modals close by explicit action, outside click, and Escape.
- Mobile uses bottom sheets, touch targets of at least 44px, safe-area support,
  keyboard-safe forms, and horizontal navigation where necessary.
- Support keyboard navigation, semantic markup, visible focus, strong contrast,
  and `prefers-reduced-motion` from the beginning.
- Do not introduce generic Bootstrap/Material styling that conflicts with Zyven.

## Architecture

Use pragmatic Clean Architecture boundaries by business feature. Avoid a global
folder containing every controller, service, or repository. A backend feature
normally contains:

```text
feature/
  api/             controllers and request/response DTOs
  application/     use cases and orchestration services
  domain/          entities, value objects, rules and repository interfaces
  infrastructure/  JPA repositories, integrations and persistence adapters
```

Use object orientation, encapsulation, polymorphism, composition, and inheritance
when they model a real domain relationship. Do not create artificial inheritance
or abstractions only to satisfy a pattern.

Frontend code follows feature boundaries as well. Keep page orchestration,
reusable UI, data-access, and domain models separate. Use signals for local state,
typed reactive forms, lazy routes, OnPush-compatible patterns, and DTOs at API
boundaries. Mock data remains in typed data-access services until its backend
endpoint is implemented.

## Clean Code Rules

- Classes and methods have one clear responsibility.
- Prefer immutable DTOs and Java records for transport data.
- Never expose JPA entities directly through REST.
- Validate requests at the API boundary and domain invariants in the domain.
- Controllers translate HTTP; application services execute use cases.
- Domain code must not depend on Spring, HTTP, JPA, or JSON concerns.
- Use constructor injection. Do not use field injection.
- Avoid static mutable state, magic values, boolean parameter traps, and broad
  utility classes.
- Exceptions must be meaningful and translated consistently by a global handler.
- Add tests in proportion to risk: domain unit tests, application tests, repository
  integration tests, API tests, and focused frontend component/service tests.
- Code identifiers are in Portuguese for domain concepts and English only for
  framework or universally technical concepts. Comments explain why, not what.

## Naming Standard

Domain concepts use Portuguese consistently across database, Java, TypeScript,
routes, screens, and labels.

- PostgreSQL table and column names are lowercase Portuguese, simple, and contain
  no underscores: `despesaitem`, `datacadastro`, `categoriaid`.
- Java classes use singular PascalCase matching the domain: `DespesaItem`.
- Collection or list screen names may use plural: `DespesaItens`.
- DTO suffixes are explicit: `DespesaItemRequest`, `DespesaItemResponse`.
- REST resources are lowercase Portuguese: `/api/despesaitens`.
- Foreign keys end in `id` without an underscore: `despesaid`.
- Constraints and indexes may use compact Portuguese names without underscores.

Do not abbreviate business names unless the abbreviation is part of the domain.
Database names must remain readable despite the no-underscore convention.

## Database Evolution

Flyway is the only mechanism allowed to change schema. Hibernate uses
`ddl-auto=validate` and must never create or mutate production tables.

- Migrations live in `backend/src/main/resources/db/migration`.
- Once applied, a migration is immutable. Never edit or delete its history.
- Every schema change receives the next version: `V2__criar_despesaitem.sql`.
- Migrations must be deterministic, transactional where PostgreSQL allows it,
  and include constraints and indexes required by the use case.
- `MigrationApplication` is the dedicated IntelliJ run target for applying pending
  migrations locally without starting the web server.

Local development credentials are intentionally insecure for now:

```text
database: zyven
username: zyven
password: zyven
host: localhost
port: 5432
```

Authentication is now implemented with username/password and optional WebAuthn
passkeys on installed devices. Device biometrics remain inside the platform
authenticator; Zyven stores public credentials, never face images. Keep password
login available as recovery. Configure the WebAuthn relying-party ID and origin
per deployment. The Spring Security JDBC repositories use fixed English SQL
identifiers, exposed as simple views over Portuguese-named tables.
Authenticated sessions last up to 30 days without activity and are stored in
PostgreSQL by Spring Session JDBC. Its fixed `spring_session` infrastructure
tables are an exception to the domain naming rule and must be evolved only by
Flyway. WebAuthn registration challenges stay in short-lived server memory;
users can restart registration after a server restart. A device-local passkey
hint may improve the sign-in UI but must never be treated as authorization.
On an installed app with a saved passkey hint, request WebAuthn authentication
before revealing the home screen on each launch. Keep password login as a
fallback if the browser requires a user gesture or authentication is cancelled.
The startup screen waits for this decision so the login form does not flash
before a saved session opens. Respect iPhone safe areas in fixed headers,
panels, and bottom controls.

## Installed App and Notifications

- The Angular PWA caches only the application shell and static assets. Do not
  cache authenticated API responses or OFX and training images in the service worker.
- The module selected in the orbital navigation is context for a new Gemini Live
  session; preserve the conversation ID when switching modules.
- Training photos stay in browser memory until the user requests AI reading;
  extracted workouts need confirmation before persistence.
- Notification suggestions are persisted and deduplicated. Device notifications
  require explicit permission; interactive actions have equivalent controls in
  the app. Remote push delivery requires its own backend subscription and sender.

## Delivery Workflow

For each requested feature:

1. Clarify the domain behavior from existing code and the request.
2. Create the next Flyway migration when persistence changes.
3. Implement domain, application, infrastructure, DTO, and API layers.
4. Replace only the relevant frontend mocks with typed API access.
5. Preserve the approved visual and animation system.
6. Verify the affected screens at mobile and desktop widths.
7. Run backend and frontend tests and builds.

Keep unrelated refactors out of feature changes. Update this guide when an
architectural or visual decision becomes a permanent project standard.
