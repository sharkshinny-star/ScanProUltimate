# Translation review of the draft strings (2026-11-08)

> **Historical (checked 2026-12-04):** every item here is done or tracked (R19, phone pass); see `audit/pending-sweep.md`. Not updated since.

Scope: the 105 strings added since F64 (`values`, `values-hi`, `values-ta`, `values-te`, `values-kn`, `values-ml`),
read side by side with the English and with the words the rest of the app already uses. This is a model's pass, not a
native speaker's: it catches wrong terms, inconsistencies, ambiguity and length, not tone. The mechanical check
(every string present in every language, placeholders matching) was already clean.

## Fixed in this pass (objective: wrong term, or a different word from the rest of the app for the same thing)

| Where | Languages | What changed |
|---|---|---|
| `doc_share_pdf_will_shrink` | all five | The quality name "Small" was left in English inside the sentence; now the same word the quality picker shows (छोटा, சிறியது, చిన్నది, ಚಿಕ್ಕದು, ചെറുത്). |
| `settings_review_mode_subtitle` | all five | The button name "Done" was left in English; now the button's own label in quotes (हो गया, முடிந்தது, పూర్తయింది, ಮುಗಿದಿದೆ, പൂർത്തിയായി). |
| Tools single-page strings (6) | hi | पृष्ठ → पेज and दस्तावेज़ → डॉक्यूमेंट: the app uses पेज 206 times and पृष्ठ 9, डॉक्यूमेंट 78 and दस्तावेज़ 7. |
| `doc_remove_tag`, `ui_password_show/hide` | hi | हटाएँ/दिखाएँ/छिपाएँ → anusvara forms (हटाएं …): the app's convention (115 to 6). |
| `whats_new_pdf_tools_title` | hi, ta, te, kn | Verbs now match the tool cards (hi जोड़ें/बांटें, ta ஒழுங்குபடுத்து, te క్రమపరచండి/కలపండి, kn ಜೋಡಿಸಿ/ಸೇರಿಸಿ). Telugu had నిర్వహించండి ("manage") and the noun విలీనం in an imperative list. |
| Tools single-page hints, `whats_new_pdf_tools_body` | te, ml | పత్రం → డాక్యుమెంట్, രേഖ → ഡോക്യുമെന്റ്, the app's word for document (80 to 4, 35 to 5). |
| Compress size strings (4) | te | పరిమాణం → సైజ్ to match the other compress strings and the app (16 to 7). |
| `tools_result_compressed_label` | te, kn, ml | Native "shrunk" words replaced with the transliterated "compress" the Compress tool uses everywhere else; ml spelling കംപ്രസ്സ് → കംപ്രസ്. |
| "% smaller" strings | ta, kn, ml | One word per language for "smaller" (ta சிறியது, kn ಚಿಕ್ಕದು, ml കുറവ്); each had two. |
| `scan_guidance_same_page` | te, ml | te చివరిదే పేజీ ("the last page") → ముందు తీసిన పేజీయే ("the same page as the one taken before"); ml కഴിഞ്ഞ → മുമ്പത്തെ. |
| `scan_status_id_composing`, `scan_status_id_compose_failed` | ta | "both sides on one page" read as "both pages on one page" (பக்கம் means both); now ஒரே தாளில் (on one sheet). |
| `doc_share_pdf_keep_under` | ta | Incomplete infinitive இதற்குக் கீழ் வைக்க → இதற்குக் குறைவாக. |
| `scan_strip_delete_hint` | ml | ഇല്ലാതാക്കാൻ → നീക്കം ചെയ്യാൻ, the word the other remove strings use. |

Lint and the string XML were checked after the edits (see `BUILD_AND_TEST.md`).

## For a native speaker to decide (tone, register, idiom; not changed)

- **Greetings**: ml `greeting_afternoon` is ശുഭദിനം ("good day"), because Malayalam has no natural "good afternoon";
  kn ಶುಭ ಅಪರಾಹ್ನ is correct but Sanskritic, ಶುಭ ಮಧ್ಯಾಹ್ನ is more everyday. All five greetings are formal.
- **Exposure** (`scan_exposure`): ta uses the coined ஒளிவெளிப்பாடு, the other four transliterate "exposure". Camera apps in
  Tamil mostly transliterate too.
- **Import** (`widget_import`): te దిగుమతి, kn ಆಮದು, ta இறக்குமதி are the trade word for import, as Google's own Android
  strings use; the rest of this app transliterates (ఇంపోర్ట్, ಇಂಪೋರ್ಟ್). Either is defensible; the widget label is short, so
  the transliteration would match the Import PDF menu item.
- **What's new copy** (`whats_new_*`): literal in all five ("seamlessly", "invalid splits", "perspective corners"); reads
  like a translation. Worth a free rewrite by a speaker.
- **Hindi register**: the Tools strings say कृपया (please); the rest of the app does not. Harmless.
- **Length**: `settings_review_mode_subtitle` is long in every language (a settings subtitle, so it wraps); `doc_share_pdf_will_shrink`
  and `scan_quality_blurry` may wrap to three lines on a 360 dp phone at a large font.
- **Still unverified on a device**: whether document tab labels truncate in Hindi, Tamil and Telugu (R41 leftover).

## How to run the next pass

Strings added after this review are the new drafts: `git diff <this commit> -- app/src/main/res/values/strings*.xml`
lists their names; print them in the six languages and read them against the glossary above (page, document, Done,
Small, compress, import, remove).

## Awaiting the owner's native read (added after the 2026-12-04 read)

| String | Languages | Added | Draft |
|---|---|---|---|
| `welcome_scan_first` ("Scan your first page", the welcome's main button) | hi, kn, ml, ta, te | F379 (U1), `df1a40e` | hi अपना पहला पेज स्कैन करें; kn ನಿಮ್ಮ ಮೊದಲ ಪುಟವನ್ನು ಸ್ಕ್ಯಾನ್ ಮಾಡಿ; ml നിങ്ങളുടെ ആദ്യ പേജ് സ്കാൻ ചെയ്യുക; ta உங்கள் முதல் பக்கத்தை ஸ்கேன் செய்யுங்கள்; te మీ మొదటి పేజీని స్కాన్ చేయండి |
| `lib_empty_clear_filters` ("Clear filters", Files with no matches) | hi, kn, ml, ta, te | F393 (U8) | hi फ़िल्टर हटाएं; kn ಫಿಲ್ಟರ್‌ಗಳನ್ನು ತೆಗೆದುಹಾಕಿ; ml ഫിൽട്ടറുകൾ നീക്കുക; ta வடிகட்டிகளை அழி; te ఫిల్టర్‌లను తీసివేయండి |
| `tools_no_match_show_all` ("Show all tools", Tools search with no hits) | hi, kn, ml, ta, te | F393 (U8) | hi सभी टूल दिखाएं; kn ಎಲ್ಲಾ ಟೂಲ್‌ಗಳನ್ನು ತೋರಿಸಿ; ml എല്ലാ ടൂളുകളും കാണിക്കുക; ta எல்லா கருவிகளையும் காட்டு; te అన్ని టూల్స్ చూపించు |
| `doc_share_pdf_options` ("Choose pages and quality…", document export sheet) | hi, kn, ml, ta, te | F394 (U5) | hi पेज और क्वालिटी चुनें…; kn ಪುಟಗಳು ಮತ್ತು ಗುಣಮಟ್ಟ ಆಯ್ಕೆಮಾಡಿ…; ml പേജുകളും ഗുണനിലവാരവും തിരഞ്ഞെടുക്കുക…; ta பக்கங்களையும் தரத்தையும் தேர்வுசெய்…; te పేజీలు, క్వాలిటీ ఎంచుకోండి… |
| `scan_guidance_auto_first` ("Hold still: capturing automatically · tap the shutter any time", camera, once) | hi, kn, ml, ta, te | F395 (U2) | hi रुकें: फ़ोटो अपने-आप ली जा रही है · शटर कभी भी दबा सकते हैं; kn ಹಿಡಿದಿರಿ: ತಾನಾಗಿ ತೆಗೆಯಲಾಗುತ್ತಿದೆ · ಯಾವಾಗ ಬೇಕಾದರೂ ಶಟರ್ ಒತ್ತಬಹುದು; ml അനങ്ങരുത്: സ്വയം എടുക്കുന്നു · എപ്പോൾ വേണമെങ്കിലും ഷട്ടർ അമർത്താം; ta அசையாதீர்கள்: தானாகப் படம் எடுக்கப்படுகிறது · எப்போது வேண்டுமானாலும் ஷட்டரைத் தட்டலாம்; te అలాగే ఉంచండి: ఆటోమేటిక్‌గా క్యాప్చర్ చేస్తోంది · ఎప్పుడైనా షట్టర్ నొక్కవచ్చు |
| `scan_quality_not_checked` ("This page's quality couldn't be checked: look it over before saving", review) | hi, kn, ml, ta, te | F407 (R177) | hi इस पेज की क्वालिटी जांची नहीं जा सकी: सेव करने से पहले इसे देख लें; kn ಈ ಪುಟದ ಗುಣಮಟ್ಟ ಪರಿಶೀಲಿಸಲಾಗಲಿಲ್ಲ: ಉಳಿಸುವ ಮೊದಲು ನೋಡಿ; ml ഈ പേജിന്റെ ഗുണനിലവാരം പരിശോധിക്കാനായില്ല: സേവ് ചെയ്യുന്നതിന് മുമ്പ് നോക്കുക; ta இந்தப் பக்கத்தின் தரத்தைச் சரிபார்க்க முடியவில்லை: சேமிக்கும் முன் பாருங்கள்; te ఈ పేజీ క్వాలిటీని తనిఖీ చేయలేకపోయాం: సేవ్ చేసే ముందు చూడండి |
| `tools_redact_done`, `tools_redact_box_done`, `tools_nup_done` (now `%1$s`/`%2$s` templates) with plurals `tools_redact_matches`, `tools_redact_areas`, `tools_redact_pages`, `tools_nup_pages`, `tools_nup_sheets`, and `tools_redact_box_apply` (now a plural): "Blacked out 1 match on 1 page", "Redact 1 area", "Placed 1 page on 1 sheet" | hi, kn, ml, ta, te | tools-convert-security-2 | Page and sheet counts carry their postposition (hi पेज पर/पेजों पर, kn ಪುಟದಲ್ಲಿ/ಪುಟಗಳಲ್ಲಿ, ml പേജിൽ/പേജുകളിൽ, ta பக்கத்தில்/பக்கங்களில், te పేజీలో/పేజీలలో); the verb stays plural for one in ta/te and needs a native read |
| `tools_pdf2excel_one_sheet` ("All pages on one sheet", PDF to Excel switch) | hi, kn, ml, ta, te | tools-convert-security-4 | hi सभी पेज एक शीट पर; kn ಎಲ್ಲಾ ಪುಟಗಳು ಒಂದೇ ಶೀಟ್‌ನಲ್ಲಿ; ml എല്ലാ പേജുകളും ഒരു ഷീറ്റിൽ; ta எல்லாப் பக்கங்களும் ஒரே ஷீட்டில்; te అన్ని పేజీలు ఒకే షీట్‌లో |
| `meta_field_*` (33 names of the details File info names itself: Name, Pages, Created, Dimensions, Camera make...) and `meta_value_owner_password`, `meta_value_xmp_present` | hi, kn, ml, ta, te | tools-convert-security-5 | Short labels in `strings_metadata.xml`; e.g. Pages hi पेज, kn ಪುಟಗಳು, ml പേജുകൾ, ta பக்கங்கள், te పేజీలు; "Turned" and "Created with" need a native read in every language |
| `tools_edit_hidden_text`, `edit_redact_no_text`, `edit_flatten_what_happens`, `edit_crop_not_redaction`, `ep2_cover_inside_drawing`, `ep2_fix_shared_drawing`, `ep2_fix_shared_drawing_elsewhere`, `ep2_fix_shared_drawing_notice` (tool names only) | hi, kn, ml, ta, te | R236 (c) | "Redact", "Redact areas", "Make searchable" and "Add text" were left in English; now each tool's own name in quotes (`tools_tile_redact`, `tools_card_redact_box`, `tools_card_ocr`, `edit_mode_short_add_text`). Check that the sentence around the quoted name still reads well |
| `msg_ocr_play_services_off` ("Text recognition needs Google Play services, which are turned off or out of date on this phone. Turn them on or update them, then try again.") | hi, kn, ml, ta, te | oem-no-gms-lowend-5 | Same opening as `msg_ocr_needs_play_services`; check "turned off or out of date" said of services |

## 2026-12-13 rebrand (F635, R321)

Machine-drafted, need a native read: `launch_tagline` ("Scan anything. Anytime.", the same wording as before the long-name interlude) and the new Play short descriptions (`store/listing/*/short.txt`) in hi, kn, ml, ta, te. The brand name itself is kept in Latin script in every language.
