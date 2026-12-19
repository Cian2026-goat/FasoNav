# Contributing to FasoNav

Thank you for your interest. This project is early-stage; clear, small contributions are very welcome.

## Workflow
1. Open or pick an issue. Larger changes: discuss first.
2. Create a branch from `main`: `feat/<topic>`, `fix/<topic>`, `docs/<topic>`.
3. Make small commits using [Conventional Commits](https://www.conventionalcommits.org/):
   - `feat(pipeline): sign corridor packages with ed25519`
   - `fix(android): handle GPS permission denial`
   - `docs(adr): add ADR 0002 on buffered corridors`
   - `test(freshness): cover reboot detection`
4. Open a Pull Request using the template. CI must pass.

## Architecture decisions
Any structural choice gets an ADR in `docs/adr/` (copy `0000-template.md`).
Never rewrite an accepted ADR: add a new one that supersedes it.

## Local setup (pipeline)
```bash
cd pipeline
python -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
ruff check .
pytest
```

## Rules
- Never commit private signing keys, `.env` files or large OSM extracts.
- Be honest in documentation: state limits, do not oversell.
