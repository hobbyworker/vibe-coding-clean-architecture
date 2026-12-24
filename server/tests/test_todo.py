"""The title rule."""

import pytest

from todo_server.domain.todo import WHITESPACE, InvalidTitle, clean_title

# Written out again from spec/README.md, so that a slip in the domain's list shows.
SPEC_WHITESPACE = [
    *range(0x09, 0x0E), 0x20, 0x85, 0xA0, 0x1680, *range(0x2000, 0x200B), 0x2028, 0x2029, 0x202F, 0x205F, 0x3000,
]  # fmt: skip


def test_the_whitespace_is_the_25_characters_of_the_spec() -> None:
    assert len(SPEC_WHITESPACE) == 25
    assert sorted(map(ord, WHITESPACE)) == SPEC_WHITESPACE


@pytest.mark.parametrize("code", SPEC_WHITESPACE, ids=lambda code: f"U+{code:04X}")
def test_whitespace_is_removed_at_both_ends_only(code: int) -> None:
    space = chr(code)
    assert clean_title(f"{space}{space}Buy{space}milk{space}") == f"Buy{space}milk"
    with pytest.raises(InvalidTitle):
        clean_title(space)


@pytest.mark.parametrize("other", ["\u001c", "\u001d", "\u001e", "\u001f", "\u200b"], ids=ascii)
def test_other_characters_stay(other: str) -> None:
    assert clean_title(f"{other}Tea{other}") == f"{other}Tea{other}"


@pytest.mark.parametrize("letter", ["가", "😀"])
def test_length_counts_code_points_after_trimming(letter: str) -> None:
    assert clean_title(f"  {letter * 200}  ") == letter * 200
    with pytest.raises(InvalidTitle):
        clean_title(letter * 201)


def test_an_empty_title_is_invalid() -> None:
    with pytest.raises(InvalidTitle):
        clean_title("")
