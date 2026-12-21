# First capture onboarding cleanup

The home CTA now enters the camera or gallery directly. The guide route, overlay, state, preferences access and dedicated tests were removed. Existing preference values are left untouched, so upgrades do not require a migration. Camera permission handling, camera prewarming after permission, system settings and gallery selection remain in the capture screen.

The unused test gallery sheet and startup MediaStore seeding were removed. Sample fish images now live in AndroidTest assets only. No device execution was performed.
