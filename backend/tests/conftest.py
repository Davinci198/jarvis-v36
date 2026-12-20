"""Shared pytest fixtures: in-memory DB fake and FastAPI test client.

Imports of FastAPI/Motor happen lazily so the pure unit tests (m3u, security,
stalker) can run with only requests + pytest installed.
"""
from __future__ import annotations

import sys
from pathlib import Path
from types import SimpleNamespace

import pytest

BACKEND_DIR = Path(__file__).resolve().parents[1]
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))


class FakeCollection:
    def __init__(self) -> None:
        self.docs: dict = {}

    async def replace_one(self, flt, doc, upsert=False):
        self.docs[flt["source_id"]] = dict(doc)
        return SimpleNamespace(matched_count=1, modified_count=1, upserted_id=None)

    async def find_one(self, flt, projection=None):
        doc = self.docs.get(flt["source_id"])
        if doc is None:
            return None
        result = dict(doc)
        result.pop("_id", None)
        return result

    async def delete_one(self, flt):
        existed = flt["source_id"] in self.docs
        self.docs.pop(flt["source_id"], None)
        return SimpleNamespace(deleted_count=int(existed))


class FakeDB:
    def __init__(self) -> None:
        self.playlists = FakeCollection()


@pytest.fixture
def jarvis_server():
    import server

    return server


@pytest.fixture
def fake_db(jarvis_server, monkeypatch):
    fake = FakeDB()
    monkeypatch.setattr(jarvis_server, "db", fake)
    # Existing endpoint tests assume an explicitly configured local-dev mode.
    # Auth-default-deny behavior is covered by dedicated tests.
    monkeypatch.setattr(jarvis_server, "ALLOW_INSECURE_LOCAL_DEV", True)
    return fake


@pytest.fixture
def client(jarvis_server, fake_db):
    from fastapi.testclient import TestClient

    # No context manager on purpose: avoids the Mongo TTL index lifespan call.
    return TestClient(jarvis_server.app)
