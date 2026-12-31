# Contributing

**UniTask is archived as of December 2026 and no longer accepts contributions, bug reports or feature requests.**

The source code is available under the [MIT License](LICENSE), so you are free to fork the project and continue it in your own repository.

## Translations in a fork

UniTask is available in English and Urdu. Text the person sees (screens, snackbar messages, notifications) belongs in `app/src/main/res/values/strings.xml`, with the Urdu version under the same name in `app/src/main/res/values-ur/strings.xml`.

A unit test (`StringResourcesParityTest`) fails if a string name exists in one language file but not the other, so add both together.
