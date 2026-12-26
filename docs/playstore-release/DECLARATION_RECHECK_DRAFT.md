# Play submission recheck — 5 December 2026

Status: source-level review only. Not an approved Play Console declaration. Git checkout, Gradle resolution, release packaging and on-device verification were unavailable. Merge these findings into the existing docs/release/PLAY_STORE_CHECKLIST.md and PLAYSTORE_DECLARATIONS.md after claiming the task on the coordination board. Do not replace newer entries wholesale.

## Data safety and privacy

Correct the checklist's statement that INTERNET is only for translation downloads. The source manifest also describes OCR model and scanner-component downloads and ML Kit diagnostic information. Google documents on-device processing of ML Kit inputs and outputs, but its SDKs can transmit technical data. Do not claim zero data collection or that the app never uses the internet.

Proposed disclosure summary: ScanPro has no developer-operated account, analytics or document processing service. Document images and OCR text are processed locally. Optional model/component downloads and Google SDK diagnostics may require connectivity. ML Kit describes device/application metadata, identifiers, configuration, performance and error information; Language ID can report identified languages and Translate can report configured languages and use Firebase installations/remote configuration. Treat SDK collection as part of the app's disclosure. Verify the exact SDK versions in the release runtime graph, including dynamic features, against the applicable vendor disclosures.

| Question | Proposed answer / action |
|---|---|
| Any collected data? | Yes; ML Kit SDK collection applies. |
| Encrypted in transit? | Google's listed ML Kit collection uses HTTPS; confirm all other release SDK paths before answering Yes. |
| Diagnostics / other app performance data | Declare applicable collected metrics; evaluate purposes including analytics and app functionality where the SDK uses data for delivery. |
| Device or other IDs | Declare applicable ML Kit and Firebase identifiers. |
| Photos, files and documents, OCR text | No automatic upload for recognition; verify all current network and sharing paths. User-directed export/share must be described according to the actual data-safety rules. |
| Shared data | ML Kit says it does not transfer the listed data to third parties; evaluate Play's service-provider exception and other SDKs separately. |
| Data deletion | No ScanPro account or developer-held document collection; verify applicable SDK deletion and support-request handling before answering. |
| Feature Delivery | Review device metadata and app version used for module delivery. |
| In-app Review | Google handles user-entered rating/review data; public reviews and closed-test feedback have distinct visibility. Verify the applicable Play disclosure treatment, rather than asserting no other SDK data. |
| User-sent support emails | Review whether diagnostic data is collected by the developer via optional support email and disclose accordingly. No automatic crash upload is described in the project docs. |

Sources:
- https://developers.google.com/ml-kit/android-data-disclosure
- https://developers.google.com/ml-kit/terms
- https://developer.android.com/guide/playcore/feature-delivery
- https://developer.android.com/guide/playcore/in-app-review

Keep the privacy policy and live Data safety answers consistent. The owner must confirm the final answers.

## Foreground service (dataSync)

Use cases: local processing — import/export and other user-initiated processing (only the use cases actually implemented).

Proposed declaration: When a user starts a long document operation, such as importing pages, recognising text, merging or compressing a PDF, or exporting a document, ScanPro carries out that operation on the device. A foreground notification indicates progress while the user switches apps. Most of these operations can be cancelled from the notification or in the app; saving a scan cannot be stopped once it has started. Interrupting the operation may require the user to repeat the work. Documents are not uploaded for these operations.

Verify actual cancellation, notification and atomic-file behaviour. Do not claim partial files are lost if the implementation safely discards them. Supply the real video specified in SCREENSHOT_SHOT_LIST_DRAFT.md. Source: https://support.google.com/googleplay/android-developer/answer/13392821?hl=en-GB

## Permissions

Source evidence: the main manifest declares CAMERA, INTERNET, USE_BIOMETRIC, FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC, POST_NOTIFICATIONS, MANAGE_EXTERNAL_STORAGE and READ_EXTERNAL_STORAGE limited to API 29. The release build with `-Pscanpro.allFilesAccess=false` selects `app/src/noAllFilesAccess/AndroidManifest.xml`, whose removal directive removes MANAGE_EXTERNAL_STORAGE. The Gradle configuration contains a Play bundle check for that permission.

This is not the final merged permission inventory: transitive manifests may contribute additional permissions and services. Inspect the exact signed AAB and every dynamic feature manifest before upload, including checks for MANAGE_EXTERNAL_STORAGE and AD_ID. Do not submit an all-files-access declaration for the build that omits it. Confirm READ_EXTERNAL_STORAGE behaviour on applicable legacy Android releases. Use the system picker in listing screenshots.

Example local evidence commands (not run here; use repo's documented JDK and build procedure):

```sh
./gradlew :app:dependencies --configuration releaseRuntimeClasspath -Pscanpro.allFilesAccess=false --max-workers=2
./gradlew :app:tasks --all
# Build the actual Play release once, with legitimate local signing settings.
./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false -Dorg.gradle.jvmargs=-Xmx3g --max-workers=2
# Inspect the produced bundle with the locally installed bundletool:
java -jar "$BUNDLETOOL_JAR" dump manifest --bundle=app/build/outputs/bundle/release/app-release.aab --module=base
```

## App access

Proposed reviewer note: No ScanPro account or login is required. The optional app lock is off on a fresh installation. Reviewers can use the scanner and PDF tools without a supplied account. Some OCR/translation models or optional feature components may need to be installed before first use.

Verify a fresh install on the actual Play build.

## Content rating

Category: utility/productivity. The documented app does not supply violence, sexual content, profanity, drug or gambling content, an in-app social network, user-to-user messaging or location sharing. It processes user-selected documents and supports user-initiated Android sharing and external links from QR codes. Answer the exact live IARC questionnaire, including any user-content, external-link or purchasing questions, based on these distinctions. Do not promise a specific age rating or answer on behalf of the rating authority.

## Health declaration

Owner's requested answer: No health features. The project checklist describes a water reminder whose two actions dismiss the notice without tracking intake or history. Confirm the actual current reminder implementation and Google's live declaration scope before filing; do not add hydration tracking or health claims without reassessing. No Health Connect feature is documented.

## Release gate

The docs can be reviewed now, but the exact release graph, full merged permission inventory, actual app access, notification behaviour, privacy policy synchronisation, store screenshots and live declarations remain verification tasks. Nothing has been submitted or published.
