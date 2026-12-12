---
name: localization-string-integrity-and-rtl
description: Audits multilingual strings.xml, format specifier argument parity, plural quantity rules, RTL layout mirroring, bi-directional text isolation, and pseudo-localization testing. Use when updating strings, adding or auditing translations (Hindi, Kannada, Malayalam, Tamil, Telugu, Arabic, etc.), or fixing string-formatting crashes.
metadata:
  author: ScanPro Team
  keywords:
  - localization
  - l10n
  - i18n
  - strings-formatting
  - rtl-mirroring
  - format-specifiers
  - plurals
  - crash-prevention
---

# Localization String Integrity & RTL Audit Skill

This skill provides protocols for auditing localized string resources, preventing fatal string formatting crashes, validating plural quantity rules, and ensuring bi-directional (RTL/LTR) layout support.

---

## 1. String Format Specifier Parity (Zero-Crash Translations)

### The Invariant
A translated string must NEVER alter the count, order, or data type of format specifiers present in the default English string. Mismatches crash the application at runtime with `UnknownFormatConversionException`, `MissingFormatArgumentException`, or `IllegalFormatConversionException`.

### Audit Rules
- [ ] **Exact Type Parity**:
  - If the base string in `res/values/strings.xml` uses `%1$d` (integer), the translated string in `res/values-hi/`, `res/values-ta/`, etc., must ALSO use `%1$d`. Replacing `%1$d` with `%1$s` or `%s` throws a fatal exception when Kotlin passes an `Int` or `Long`.
  - Conversely, string arguments (`%1$s`) must not be converted to numbers (`%1$d`).
- [ ] **Positional Specifiers (`%1$s`, `%2$d`)**:
  - Every string with 2 or more format arguments MUST use positional indices (`%1$s`, `%2$s`), allowing translators to reorder words according to the target language's grammatical syntax without corrupting argument binding.
- [ ] **Escaped Special Characters**:
  - Unescaped single quotes (`'`) or unescaped ampersands (`&`) in XML string definitions truncate text or break XML parsing. Always write `\'` or use XML entities (`&amp;`).
  - Literal percent signs must be written as `%%` to avoid being parsed as formatting tokens.

---

## 2. Plurals (`<plurals>`) & Quantity Rules

### Audit Rules
- [ ] **Language-Specific Quantity Categories**:
  - English only requires `one` and `other`.
  - Indian languages and other language families (e.g. Slavic, Arabic) have distinct rules for `zero`, `one`, `two`, `few`, `many`, and `other`.
  - Ensure all required quantity categories defined for the locale in the Unicode CLDR (Common Locale Data Repository) are populated.
- [ ] **Never Hardcode "1" in the `one` Category**:
  - Always use `%d` even inside `<item quantity="one">` (e.g. `%d page`, not `1 page`), as some languages use `one` for numbers ending in 1 (e.g. 21, 31, 41) rather than strictly the integer 1.

---

## 3. Right-to-Left (RTL) Layout & Bi-Directional Text

### Audit Rules
- [ ] **Start/End vs Left/Right**:
  - In Compose and XML layouts, never use `left` / `right` for margins, padding, or gravity. Always use `start` / `end` (`Modifier.padding(start = 16.dp, end = 16.dp)`), allowing Android to mirror the UI automatically in RTL locales (Arabic, Hebrew, Urdu).
- [ ] **Bi-Directional Text Isolation (Bidi)**:
  - When embedding numbers, file paths, or English document names inside translated RTL strings, wrap dynamic content with Unicode Bidi control characters (`\u2066` / `\u2069` or `BidiFormatter.unicodeWrap(...)`) to prevent numbers from flipping punctuation backwards.
- [ ] **Icon Mirroring**:
  - Navigation icons representing direction (e.g., `Icons.AutoMirrored.Filled.ArrowBack`) must use auto-mirrored variants so they point in the correct direction for RTL users.
  - Symmetrical icons (e.g. camera, search, settings, share) must NOT be mirrored.

---

## 4. Automated Translation Validation Script

Verify translations prior to release using an automated format checker:
```bash
# Verify string format specifiers match between default and translated resources
python3 -c "
import xml.etree.ElementTree as ET
import re, glob

base = {e.attrib['name']: re.findall(r'%[0-9]*\$?[a-zA-Z]', e.text or '') 
        for e in ET.parse('app/src/main/res/values/strings.xml').getroot().findall('string')}

for f in glob.glob('app/src/main/res/values-*/strings.xml'):
    root = ET.parse(f).getroot()
    for e in root.findall('string'):
        name = e.attrib.get('name')
        if name in base:
            spec = re.findall(r'%[0-9]*\$?[a-zA-Z]', e.text or '')
            if sorted(spec) != sorted(base[name]):
                print(f'MISMATCH in {f}: {name} -> expected {base[name]}, got {spec}')
"
```
