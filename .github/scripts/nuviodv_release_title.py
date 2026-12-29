"""Print the title of the GitHub release of a NuvioDV version."""

import re
import sys

# Installed apps up to 1.1.0-nuviodv.53 cannot read a tag like v1.1.0.54. They fall back to the release title,
# which must then be exactly the old form: 1.1.0-nuviodv.54, nothing before or after it.
# Set this to False once the owner's Desktop, phone and tablet all run a version with four numbers.
OLD_FORM_TITLE = True


def title(version, old_form=OLD_FORM_TITLE):
    match = re.fullmatch(r"(\d+\.\d+\.\d+)\.([1-9]\d*)", version)
    if match is None:
        raise ValueError(f"Not a NuvioDV version with four numbers: {version}")
    return f"{match[1]}-nuviodv.{match[2]}" if old_form else version


if __name__ == "__main__":
    print(title(sys.argv[1]))
