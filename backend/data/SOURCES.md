# Development question corpus

The category scheme was replaced: `KRISHNA`, `RADHA`, `RAM`, `HANUMAN`, `SHIV`, and `TRADITIONAL` are gone. The only valid categories now are `PRAANDHAN`, `MANGALACHARAN`, and `NARAYAN_KAVACH`. The original 60-question Sanskrit stotra seed (Rama Raksha Stotra, Achyutashtakam, Shiva Panchakshara Stotra, Madhurashtakam — all tagged under the old categories) was retired along with it: migration `V3__replace_bhakti_categories.sql` deletes those rows and swaps the `category` `CHECK` constraint. `questions.json` and `V4__praandhan_seed.sql` contain the full replacement corpus, 78 questions.

## Composition of the 78 questions

| Category | Count | Content |
| --- | --- | --- |
| `MANGALACHARAN` | 8 | A chain of short Sanskrit invocation verses (guru-pranama, panca-tattva pranama, Gaura-Nitai pranama, etc.) |
| `NARAYAN_KAVACH` | 40 | Line-level completions from the Narayana-kavaca (Srimad Bhagavatam, Canto 6) — each of the 20 verses in the source handout split into its 2 natural half-lines, each quizzed as its own "complete the line" question. The source handout numbers 20 verses; the requester separately counted 42 lines in their own copy, so this set (40) may be missing 1-2 lines from a fuller edition — not reconciled, since this content is explicitly unverified (see below). |
| `PRAANDHAN` | 30 | Two sub-groups, see below |

`PRAANDHAN` combines two independently produced batches:
- **16 questions**: Hindi padas/doha/savaiya by Surdas, Mirabai, and Raskhan. These **were** independently verified — each line was fetched and confirmed against a real source (mostly hindwi.org, plus kavitakosh.org and kaavyaalaya.org for two lines whose original URLs 404'd). Distractors are genuine fragments pooled from the same poets (Raskhan's 2 questions needed to cross-pool with Surdas/Mirabai fragments, since Raskhan alone didn't have 4 genuine lines in this batch — noted per question).
- **14 questions + the 18 `MANGALACHARAN`/`NARAYAN_KAVACH` questions**: sourced from a "Nimai Pathshala" kirtan study-group handout (Mangalacharan, Narayana-kavaca, and assorted Gaudiya Vaishnava kirtans — Narottama Dasa, Govinda Dasa Kaviraja, Jayadeva's Gita Govinda, and others). **These were explicitly not independently verified against any external source, per the requester's instruction.** The handout itself was OCR'd with spacing/joining errors; only mechanical cleanup was applied (closing up split words, restoring an obvious dropped avagraha) — no substitution of a "more correct" remembered edition. Each such question's `explanation` field says so directly. `sourceReference` for these 32 questions is a placeholder (`https://example.org/source/<slug>`), not a real citation — also by explicit instruction, since nothing was checked against a live source.

Distractors throughout are genuine fragments from elsewhere in the same category's pool, never invented text, following the project's original policy — except for the sourcing-rigor caveat above for the 32 unverified questions, where "genuine" means "present in the handout," not "externally confirmed."

Underlying compositions are centuries-old devotional literature and in the public domain; `rightsStatus` is `PUBLIC_DOMAIN` throughout. The handout itself ("Nimai Pathshala", Delhi NCR) is a modern compilation and is not claimed as a rights holder — it was used only as a text source for already-public-domain verses.

## Import

`questions.json` mirrors the committed seed (`V4__praandhan_seed.sql`, on top of the schema/cleanup migration `V3__replace_bhakti_categories.sql`). Do not regenerate an applied migration; use the importer for future additions. `scripts/build-bhajan-seed.mjs` generated the now-retired Sanskrit corpus and is historical only — it still targets the old category set and must not be rerun against the current schema.

Set `QUESTION_IMPORT` to an absolute local JSON file path and restart the backend to import additions. The whole batch is validated and inserted in one transaction. Existing IDs are immutable and skipped; new questions require unique text and exactly four distinct options, one correct answer, a supported category (`PRAANDHAN`, `MANGALACHARAN`, `NARAYAN_KAVACH`), difficulty, HTTPS source, and recognized rights status. Review provenance before import: a rights label supplied by an operator is not automatic copyright verification. Remove `QUESTION_IMPORT` after the import. There is no unauthenticated web upload endpoint.

Only Mixed and these three categories exist now; available round sizes depend on difficulty spread within each category and the reserved tie-break questions — the API reports the maximum supported size for each category rather than a fixed number.
