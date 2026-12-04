from unittest import TestCase, main

from release_version import check, version


class ReleaseVersionTest(TestCase):
    def test_requires_increasing_code_across_candidates_and_stable_tags(self):
        previous = {"v0.9.11": 20, "v1.0.0-rc.1": 21}
        self.assertEqual(check("v1.0.0", ("1.0.0", 22), previous), "v1.0.0-rc.1")
        for code in (19, 20, 21):
            with self.assertRaises(ValueError):
                check("v1.0.0", ("1.0.0", code), previous)

    def test_refuses_duplicate_or_mismatched_tags_and_a_package_change(self):
        with self.assertRaises(ValueError):
            check("v1.0.0", ("1.0.0", 22), {"v1.0.0": 21})
        with self.assertRaises(ValueError):
            check("v1.0.0", ("1.0.0-rc.1", 21), {})
        with self.assertRaises(ValueError):
            version('applicationId = "other.app"\nversionName = "1.0.0"\nversionCode = 22\n')


if __name__ == "__main__":
    main()
