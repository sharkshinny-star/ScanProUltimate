---
name: android-saf-and-scoped-storage
description: Audits Android Storage Access Framework (SAF), Scoped Storage compliance, FileProvider content URIs, transient and persistable URI permissions, and inter-app file sharing. Use when implementing PDF/image export, file picking, external folder selection, backup restore, or sharing intents.
metadata:
  author: ScanPro Team
  keywords:
  - storage-access-framework
  - saf
  - scoped-storage
  - fileprovider
  - content-uris
  - file-sharing
  - uri-permissions
---

# Android SAF & Scoped Storage Audit Skill

This skill provides protocols for auditing storage operations, external file access, secure `FileProvider` usage, and Scoped Storage compatibility across Android 10 through 15 (API 29–35).

---

## 1. File Sharing & FileProvider Security

### The Invariant
External sharing (PDF, JPEG, `.spk` backup) must NEVER expose raw `file://` URIs to other apps (preventing `FileUriExposedException` and security sandbox escapes). All shared files must use secure `content://` URIs.

### Audit Rules
- [ ] **FileProvider Authority & Paths**:
  - `file_paths.xml` must strictly expose only the necessary cache/files directories (e.g., `<cache-path name="shared_pdfs" path="pdf_shares/" />`).
  - Never expose `<root-path path="." />`.
- [ ] **Grant Permission Flags**:
  - All outgoing `Intent.ACTION_SEND` or `ACTION_SEND_MULTIPLE` intents must specify:
    ```kotlin
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ```
  - For receiving components (`ClipData`), attach the content URI to `intent.clipData` so permission propagation is honored by target apps on Android 8.0+.
- [ ] **Caller Sanitization**: Receiving intents (`getParcelableExtra`, `data?.data`) from other apps must validate scheme (`content`), prevent path traversal, and use `ContentResolver.openInputStream(uri)`.

---

## 2. Storage Access Framework (SAF) & Scoped Storage

### Audit Rules
- [ ] **Document Creation / Saving**:
  - Saving files to user-selected destinations must use `ActivityResultContracts.CreateDocument("application/pdf")`.
  - Stream writes to the resulting `content://` URI using:
    ```kotlin
    context.contentResolver.openOutputStream(targetUri)?.use { output ->
        sourceFile.inputStream().use { input -> input.copyTo(output) }
    }
    ```
- [ ] **Persistent Permissions for Export Folders**:
  - When the user selects a persistent backup/export folder via `ACTION_OPEN_DOCUMENT_TREE`, take persistent permissions immediately:
    ```kotlin
    context.contentResolver.takePersistableUriPermission(
        treeUri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    )
    ```
  - Handle permission revocation gracefully (if the user unmounts SD card or revokes SAF access in system settings).
- [ ] **No Legacy Storage Permission Dependencies**:
  - Verify the app does not rely on deprecated `WRITE_EXTERNAL_STORAGE` or `requestLegacyExternalStorage=true` on Android 10+.

---

## 3. Temporary File Sanitization & Leak Prevention

### Audit Rules
- [ ] **Cache Hygiene**: Files generated for transient sharing in `cacheDir` (e.g. `pdf_shares/share_*.pdf`) must have an automated lifecycle cleanup strategy (e.g. purge files older than 24 hours on app launch).
- [ ] **Safe MIME Types**: Ensure accurate MIME types are attached:
  - PDF: `application/pdf`
  - Images: `image/jpeg` or `image/png`
  - Backups: `application/octet-stream` or custom vendor MIME type
- [ ] **Stream Buffer Flushing**: Always close and flush output streams before resolving file sizes or dispatching sharing intents.
