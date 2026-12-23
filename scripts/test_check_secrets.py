import unittest

from check_secrets import problems


class CheckSecretsTest(unittest.TestCase):
    def test_keys_are_found_with_their_line(self):
        # Put together here, so that this file does not contain one itself.
        token = b"gh" + b"p_" + b"a1B2" * 9
        self.assertEqual(problems("notes.md", b"one\ntwo " + token + b"\n"), [("GitHub token", 2)])
        header = b"-----BEGIN " + b"PRIVATE KEY-----"
        self.assertEqual(problems("a.json", b'{"private_key": "' + header + b"\\n" + b"MIIEvQIBADANBgkqhkiG9w0BAQEF" * 2 + b'"}'), [("private key", 1)])
        self.assertEqual(problems("gradle.properties", b"RELEASE_KEY_PASSWORD=" + b"hunter22\n"), [("signing password in a settings file", 1)])

    def test_signing_and_settings_files_are_refused_by_name(self):
        for path in ("app/release.jks", "backend/.dev.vars", "ui/.env", "ui/.env.production", "local.properties"):
            self.assertEqual(problems(path, b""), [("signing or settings file", 0)], path)

    def test_examples_and_code_that_only_mentions_keys_pass(self):
        self.assertEqual(problems("backend/.dev.vars.example", b"ADMIN_SETUP_TOKEN=replace-me\n"), [])
        self.assertEqual(problems("a.ts", b"pem.replace('-----BEGIN " + b"PRIVATE KEY-----', '')"), [])
        self.assertEqual(problems("app/build.gradle.kts", b'storePassword = localProps.getProperty("x")\n    storePassword = keystorePassword\n'), [])
        self.assertEqual(problems("docs.md", b'access_key = "' + b"AKIA" + b'IOSFODNN7EXAMPLE"\n'), [])

    def test_a_password_written_into_the_build_file_is_found(self):
        self.assertEqual(problems("app/build.gradle.kts", b"storePassword" + b' = "hunter22"\n'), [("signing password", 1)])

    def test_only_the_public_firebase_key_is_allowed_and_only_in_its_file(self):
        key = b"AI" + b"za" + b"Sy4bQ9" * 5 + b"z1234"
        self.assertEqual(problems("app/google-services.json", key), [])
        self.assertEqual(problems("app/other.json", key), [("Google API key", 1)])


if __name__ == "__main__":
    unittest.main()
