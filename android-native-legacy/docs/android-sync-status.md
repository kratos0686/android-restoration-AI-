# Android sync: what works and what is stubbed

Status as of 2026-12-02, branch `claude/project-thread-ahhlu6`. Follows the field-app plan
(outbox + `POST /api/projects/:id/sync`, media upload, meter OCR).

## Working on the phone

| Piece | Where |
| --- | --- |
| Photo capture (CameraX), per job and room, stored in Room | `ui/CameraCapture.kt`, `ui/JobsScreen.kt` (`PhotosContent`), `data/SyncEntities.kt` (`PhotoEntity`) |
| Compression to 2048 px / 2 MB, EXIF rotation | `sync/ImageCompressor.kt`, `sync/core/ImageSizing.kt` |
| Outbox: every room, reading, moisture reading and photo change writes a `WireOp` in the same transaction | `data/Repository.kt`, `data/SyncStore.kt` |
| Sync client (Retrofit/OkHttp/Moshi), bearer token, refresh once on 401 | `sync/core/ApiClient.kt`, `sync/core/AuthInterceptor.kt`, `sync/core/SyncApi.kt` |
| Push/pull in batches of 200 with cursor and `hasMore` | `sync/core/SyncEngine.kt` |
| Media upload (multipart `file` + `mediaId`), then a photo op with the durable URL | `sync/core/MediaUploader.kt` |
| WorkManager: one-off sync after saves (needs network, exponential backoff) and a 15-minute sweep | `sync/SyncWorker.kt`, `sync/SyncScheduler.kt` |
| Meter OCR: ML Kit on device, parser for temp / RH / moisture, server fallback below 0.5 confidence when online | `sync/MlKitTextRecognizer.kt`, `sync/core/MeterTextParser.kt`, `sync/core/MeterOcr.kt` |
| Sync status line on each job (linked / pending / synced / error) | `ui/JobsScreen.kt` (`SyncStatusRow`) |
| Database v3 migration (keeps existing jobs) | `data/ModelsAndDatabase.kt` (`MIGRATION_2_3`) |

Tests: `app/src/test/java/com/restorationai/android/sync/core/` (34 plain JVM tests: parser, sizing,
auth, sync engine, uploader) and `data/SyncOutboxTest.kt` (Robolectric, outbox and photo queue).

## Stubbed, and what replaces each stub

1. **Sign-in.** `SyncServices.tokenProvider` defaults to `NoAuthTokenProvider` (no token). When
   Firebase Auth is added, set it at startup to return `currentUser.getIdToken(force)`. A second 401
   shows "Sign in again to sync" on the job.
2. **Backend address.** `API_BASE_URL` is empty by default, so sync is off and the app is fully
   offline. Set it with `-PapiBaseUrl=` or `.env` once the web API is deployed.
3. **Linking jobs.** A phone job syncs only after it is linked to its web project id (tap the cloud
   line under the job title). Creating the web project from the phone is not built.
4. **Pulled changes.** Items from the server (web edits, other phones) are saved raw in
   `remote_items` but not merged into the job screens yet.
5. **Conflicts.** `baseRev` is sent as null (last writer wins on the server). Conflicts are counted
   in `sync_state.conflicts` but not shown.
6. **What syncs.** Rooms, atmospheric readings, moisture readings and photos. Levels, equipment,
   tasks and notes are not queued yet.
7. **Server OCR fallback.** Calls `POST /ai/meter-ocr`; only does anything once the backend exists.
8. **One worker.** The plan had separate media and sync workers; one worker runs upload then sync,
   which keeps the order guaranteed.
9. **CI / internal release.** No CI workflow yet. Build the debug APK locally (see README).
