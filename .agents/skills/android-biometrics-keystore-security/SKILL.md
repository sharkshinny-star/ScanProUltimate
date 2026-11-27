---
name: android-biometrics-keystore-security
description: Audits Android BiometricPrompt authentication, hardware-backed Android Keystore master keys, cryptographic cipher operations, biometric error handling, lockout prevention, and private folder protection. Use when implementing or auditing biometric authentication, PIN fallback, folder lock transitions, or secure local data encryption.
metadata:
  author: ScanPro Team
  keywords:
  - biometrics
  - biometricprompt
  - keystore
  - hardware-backed-keys
  - tee-strongbox
  - folder-lock
  - authentication-resilience
  - cryptography
---

# Android Biometrics & Keystore Security Audit Skill

This skill provides protocols for auditing biometric authentication flows, hardware-backed Keystore security, cryptographic key invalidation, and private folder protection in ScanPro Ultimate.

---

## 1. BiometricPrompt Error Handling & Lockout Recovery

### The Invariant
A user must NEVER be permanently locked out of their private documents due to biometric sensor failure, temporary lockouts, or enrollment changes.

### Audit Rules
- [ ] **Device Credential Fallback**:
  - Always allow system PIN/pattern/password as an authentication fallback when configuring `BiometricPrompt.PromptInfo`:
    ```kotlin
    setAllowedAuthenticators(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or 
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
    )
    ```
  - Note: Do NOT call `setNegativeButtonText(...)` if `DEVICE_CREDENTIAL` is allowed (Android throws an `IllegalArgumentException` if both are set).
- [ ] **Error Code Resilience**:
  - Properly handle all `BiometricPrompt.AuthenticationCallback.onAuthenticationError` codes:
    - `ERROR_LOCKOUT`: Biometric sensor temporarily locked (too many failed attempts). Instruct user to use device PIN or wait 30 seconds.
    - `ERROR_LOCKOUT_PERMANENT`: Strong auth required. Fallback to PIN/Password.
    - `ERROR_USER_CANCELED` / `ERROR_NEGATIVE_BUTTON`: User dismissed dialog. Reset authentication state gracefully without error toast spam.
    - `ERROR_NO_BIOMETRICS` / `ERROR_HW_UNAVAILABLE`: Sensor absent or unavailable. Provide alternative passcode protection.

---

## 2. Android Keystore & Cryptographic Security

### Audit Rules
- [ ] **Hardware-Backed Master Keys**:
  - Keys generated in Android Keystore (`AndroidKeyStore`) must require hardware protection:
    ```kotlin
    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setIsStrongBoxBacked(isStrongBoxAvailable) // fallback to standard TEE if StrongBox absent
    ```
- [ ] **Biometric Enrollment Changes (Android 11+)**:
  - If keys are invalidated when new fingerprints or faces are enrolled (`setInvalidatedByBiometricEnrollment(true)`), provide a recovery path (e.g. master password or re-encryption) rather than silently losing access to encrypted files.
- [ ] **Zeroization of Sensitive Arrays**:
  - After using passphrases or cryptographic key arrays in memory, immediately wipe them with zeroes (`Arrays.fill(chars, '\u0000')` or `Arrays.fill(bytes, 0.toByte())`). Never leave credentials in immutable Java `String`s.

---

## 3. FolderLock Security & Session Invalidation

### Audit Rules
- [ ] **Strict Timeout / Background Relocking**:
  - Unlocked folder state must automatically invalidate when:
    1. The app moves to the background (`Lifecycle.Event.ON_STOP`).
    2. An inactivity timer expires (e.g. 5 minutes).
    3. The user manually taps lock.
- [ ] **Immediate UI State Reset**:
  - Relocking must immediately clear all selection sets, cache buffers, and active file handles referencing private documents.
- [ ] **ViewModel-Enforced Authorization**:
  - ViewModels must verify folder authorization on every operation:
    ```kotlin
    if (FolderLock.hides(hiddenFolders, document.folderName)) {
        throw SecurityException("Access to locked folder denied")
    }
    ```
