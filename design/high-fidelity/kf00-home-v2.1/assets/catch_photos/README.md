# Catch photo input contract

The original catch photo is user-uploaded media, attached to a saved FishRecord and loaded at runtime. KF00 does not require a fixed fish-photo binary to be committed into this public design package.

- Runtime source: user-selected original photo / FishRecord.photoUri.
- Main card: preserve the complete fish; default to ContentScale.Fit.
- Carousel side cards: use neighboring saved FishRecord photos.
- Public design preview: keep an explicit placeholder until a user-provided review photo is supplied.
- Do not use generated fish/person imagery as a substitute for a real catch record.
- Do not copy identifiable user-uploaded media into the public repository without explicit publication authorization.

The existing repository fixture app/src/main/assets/home_normal/fish_record/sample_recent_catch.jpg remains a legacy sample with unverified provenance/publication rights and is not the KF00 source photo.
