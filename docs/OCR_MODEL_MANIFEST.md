# OCR model manifest (DRAFT, Phase 1, T102)

Source: MakeACopy `76fb11245b4ae985cad762e285de0934eb2269b8`, `app/src/main/assets/paddleocr/v5/` (hashes computed by T102 from
the checked-out files; they match upstream's own `SHA256SUMS` for the dictionaries; model hashes are pinned only by
MakeACopy's Gradle task `verifyModelAssetSha256`, which was **not run**). Git LFS is not used: the files are real binaries.
No file has been copied into ScanPro. Licence column is what upstream *claims* (see `UPSTREAM_PROVENANCE.md`); the
Hugging Face model card for PP-OCRv6 was not checked (no network use beyond the clone).

| File | Kind | Script | Bytes | SHA-256 |
|---|---|---|---|---|
| `PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Chinese/Japanese + generic multilingual | 16442228 | `1d73b6e2ee6cbd02cabfac6ef9b6a48e62ae76ae02200ea23ac57b121e29697c` |
| `PP-OCRv5_mobile_rec.ncnn.param` | recognition | Chinese/Japanese + generic multilingual | 19336 | `86f8c19a9b2ecf83143b0fdf0060ce07e092260ed5615fc5bb552900c3a5df91` |
| `PP-OCRv5_mobile_rec_dict.txt` | dictionary | Chinese/Japanese + generic multilingual | 74014 | `e5f8ca61ba03d3a247d06b013119982fa6de2bd48a846018b67bca57ffc56de1` |
| `PP-OCRv6_small_rec.ncnn.bin` | recognition (v6 small, 2nd opinion) | Latin + Chinese + Japanese (retry pass) | 21066500 | `40f8afb7b9d835e8f5b7d03bd08d74d0f762b27999d05ffdf4644c1c4b24f798` |
| `PP-OCRv6_small_rec.ncnn.param` | recognition (v6 small, 2nd opinion) | Latin + Chinese + Japanese (retry pass) | 13845 | `70526085ef82c9998bb9f3367423c5aaf61fbf8f5cb834f3653399056a0bee38` |
| `PP-OCRv6_small_rec_dict.txt` | dictionary | Latin + Chinese + Japanese (retry pass) | 74949 | `d051391881962ec266c4b4ee7b6a493fa2aeabaa2cd9ee369148cf3f6980af99` |
| `arabic_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Arabic/Persian | 7906404 | `4780bb73db974dcd968ae787ee6e5741ba149310a3df0765d9afc6cacbcdd4d2` |
| `arabic_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Arabic/Persian | 19343 | `63e4c617b974aa5e691b389dcf38e95f8b1103ffdab76ea10b634ffc0749c0da` |
| `arabic_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Arabic/Persian | 2371 | `2a215ea5877f01b1f8c8803783cda73707222c39a84d4a6cfee9ef502c48248e` |
| `cyrillic_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Cyrillic (broad) | 7956256 | `f97be8e5ad953b98a3e4081ab9906b7e0230ca3d8bc72dc04a9d54809bfb5625` |
| `cyrillic_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Cyrillic (broad) | 19358 | `d6fefa7a44a319f2a29c19f97914af952277c7684f0b522ac9d80e381b19780d` |
| `cyrillic_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Cyrillic (broad) | 2783 | `5fc393a91808ca21ba2e34596b40cbf51563fc2d76195d2d70c7053af496843f` |
| `det.ncnn.bin` | detection | script-independent (detection) | 4685856 | `7f4635ba0c8933707ad5cb3ceadaba8a7165fbb906fc1378ae8249de0b2132d8` |
| `det.ncnn.param` | detection | script-independent (detection) | 23530 | `e8edfc052be45735978adb8b7da9a03b1bac01bb8a6653a36993a402f6b38922` |
| `devanagari_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Devanagari | 7819768 | `33879b7a00d5847406d4bdf1ddc1f0b68a648e6fcc9993f0ad55ce1d321cac84` |
| `devanagari_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Devanagari | 19359 | `173c4c77e699e5c6a222662d4ed895d62c9055d378e099fede68d4f5ece4b9cd` |
| `devanagari_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Devanagari | 1945 | `0971b9ee81af10e7e1c61a95c3ee3e6a3d467615c73a22a372a4abdf90ffae4d` |
| `el_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Greek | 7716192 | `a3191739f25f50f470f3c5eac032c27c9ca3bce69d08673a72c80ff7f9d252b2` |
| `el_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Greek | 19367 | `76c812799202e09210a97873df75c62834fc5f5dc5d663bcbc2b5971c323aea2` |
| `el_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Greek | 1105 | `e1b4d3316673fee504b971fd3887a0a97541f628c048c02e89099428d1f4ade1` |
| `eslav_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | East Slavic | 7795084 | `f4cd6a8d131edcea702e79e4fddd5e9f342cb2dde37a913f8e46fd92ef4ee367` |
| `eslav_PP-OCRv5_mobile_rec.ncnn.param` | recognition | East Slavic | 19359 | `7ee6a891167c78c5ef074655b3c772cec98cf117d65b0e6e811219bc09a93412` |
| `eslav_PP-OCRv5_mobile_rec_dict.txt` | dictionary | East Slavic | 1665 | `f4a227901daa0e4557aaf0a8f2747cff5a2072e38c783ebe57d473a8ad7820de` |
| `latin_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Latin | 7949480 | `49df8536bd1caf3240ae035623964d589d97e013c7e133064373f16a4643bc6e` |
| `latin_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Latin | 19352 | `f2e815efc778054ea6d495350906bd636d95ff9fd8ed82cd3a75f601f862f3ab` |
| `latin_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Latin | 2618 | `b95923300a0656f8169feee90143cbfcdb62d82a37b54e6b12c224c3e584916f` |
| `th_PP-OCRv5_mobile_rec.ncnn.bin` | recognition | Thai | 7798472 | `92fcbfca916abee8ffd9a22814bbbeddac099086217254c63c237cbbe19acd3a` |
| `th_PP-OCRv5_mobile_rec.ncnn.param` | recognition | Thai | 19338 | `1bcba951839d4dc23c545e08e7bec6cd7e395a0847cc4adc3ef5db08b2281ea3` |
| `th_PP-OCRv5_mobile_rec_dict.txt` | dictionary | Thai | 1769 | `ff39ea2785d67dcf5f821e7696ce528f3788fb80615a7bfff11415090b85172c` |

DocQuadNet-256 (corner detector, `app/src/main/assets/docquad/`):

| File | Kind | Bytes | SHA-256 |
|---|---|---|---|
| `docquadnet256_trained_opset17.ncnn.param` | corner model graph | 13650 | `121915af06b3f5856cd15c42c0e5ed8d28b7de93d2ea9f0adf62b84637cece9f` |
| `docquadnet256_trained_opset17.ncnn.bin` | corner model weights | 13275472 | `e48a54ab5d9ca1a2b4f23aa1f2b56b2480c3bb19caa036e02e1d7d0413b41c0a` |

Licence (all PaddleOCR files): Apache 2.0, Copyright PaddlePaddle Authors, per upstream's `third_party_licenses/paddleocr/README.md`.
DocQuadNet: Apache 2.0, Copyright 2026 Christian Kierdorf, per `OPEN-SOURCE-LICENSES.md`; **training-data terms unclear, see the report**.
Model version: PP-OCRv5 mobile (det, 8 rec group models), PP-OCRv6 small rec; converted ONNX to NCNN by upstream
(`scripts/convert_models_to_ncnn.sh`, not run). Dictionaries come from each model's `inference.yml`; blank=0, space token appended by the loader.
Open: no `cls` (text-angle) model is shipped; ScanPro must decide orientation handling itself.
