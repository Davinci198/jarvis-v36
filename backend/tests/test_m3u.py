"""Unit tests for the M3U parser."""
from m3u import detect_kind, parse_m3u


def test_parses_attributes_and_kinds():
    content = """#EXTM3U
#EXTINF:-1 tvg-id="bbc1.uk" tvg-logo="http://logo.tld/bbc.png" group-title="UK News",BBC One
http://stream.tld/bbc1.m3u8
#EXTINF:-1 group-title="Movies",The Matrix
http://stream.tld/matrix.mp4
#EXTINF:-1 group-title="TV Series",Breaking Bad S01E01
http://stream.tld/bb_s01e01.mkv
"""
    channels = parse_m3u(content)
    assert len(channels) == 3
    assert [c["kind"] for c in channels] == ["live", "vod", "series"]
    assert channels[0]["name"] == "BBC One"
    assert channels[0]["logo"] == "http://logo.tld/bbc.png"
    assert channels[0]["group"] == "UK News"
    assert channels[0]["tvg_id"] == "bbc1.uk"
    assert all(len(c["id"]) >= 16 for c in channels)


def test_ids_are_stable_across_parses():
    content = """#EXTM3U
#EXTINF:-1 tvg-id="a" group-title="News",Alpha
http://x/alpha.m3u8
#EXTINF:-1 group-title="News",Beta
http://x/beta.m3u8
"""
    first = parse_m3u(content)
    second = parse_m3u(content)
    assert [c["id"] for c in first] == [c["id"] for c in second]
    assert first[0]["id"] != first[1]["id"]


def test_duplicate_lines_get_distinct_ids():
    content = """#EXTM3U
#EXTINF:-1 group-title="News",Same
http://x/same.m3u8
#EXTINF:-1 group-title="News",Same
http://x/same.m3u8
"""
    channels = parse_m3u(content)
    assert len(channels) == 2
    assert channels[0]["id"] != channels[1]["id"]
    assert parse_m3u(content)[1]["id"] == channels[1]["id"]


def test_extinf_without_comma_uses_tvg_name():
    content = """#EXTM3U
#EXTINF:-1 tvg-id="id1" tvg-name="No Comma Channel" group-title="News"
http://x/nocomma.m3u8
"""
    channels = parse_m3u(content)
    assert len(channels) == 1
    assert channels[0]["name"] == "No Comma Channel"
    assert channels[0]["group"] == "News"


def test_extgrp_sets_group():
    content = """#EXTM3U
#EXTINF:-1,Channel One
#EXTGRP:Sports
http://x/one.m3u8
#EXTINF:-1,Channel Two
#EXTGRP:Kids
http://x/two.m3u8
"""
    channels = parse_m3u(content)
    assert [c["group"] for c in channels] == ["Sports", "Kids"]


def test_name_with_comma_is_kept():
    content = """#EXTM3U
#EXTINF:-1 group-title="News",Hello, World
http://x/hw.m3u8
"""
    channels = parse_m3u(content)
    assert channels[0]["name"] == "Hello, World"


def test_malformed_extinf_is_dropped():
    content = """#EXTM3U
#EXTINF
http://x/orphan.m3u8
#EXTINF:-1,Valid
http://x/valid.m3u8
"""
    channels = parse_m3u(content)
    assert [c["name"] for c in channels] == ["Valid"]


def test_detect_kind_uses_whole_words():
    assert detect_kind("Showtime", "http://x/a.m3u8") == "live"
    assert detect_kind("TV Shows", "http://x/a.m3u8") == "series"
    assert detect_kind("Movies", "http://x/a.m3u8") == "vod"
    assert detect_kind("", "http://x/movie.mp4?token=1") == "vod"
    assert detect_kind("", "http://x/live.m3u8") == "live"


def test_empty_and_garbage_input():
    assert parse_m3u("") == []
    assert parse_m3u("#EXTM3U\n# a comment\n") == []
