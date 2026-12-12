from __future__ import annotations

import argparse
import subprocess
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]


def run(command: list[str], *, cwd: Path = REPO_ROOT) -> None:
    subprocess.run(command, cwd=cwd, check=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate a local simulated dataset and train a versioned, checksummed model bundle.")
    parser.add_argument("--artifact-dir", type=Path, default=REPO_ROOT / "apps/ml-service/artifacts")
    parser.add_argument("--work-dir", type=Path, default=None, help="Optional generated dataset location; defaults to a temporary directory.")
    parser.add_argument("--episodes-per-class", type=int, default=40)
    parser.add_argument("--seed", type=int, default=20260404)
    parser.add_argument("--random-state", type=int, default=42)
    parser.add_argument("--model-version", default=None, help="Optional explicit version; must match the generated configuration.")
    parser.add_argument("--results-md", type=Path, default=REPO_ROOT / "ml/evaluation/RESULTS.md")
    parser.add_argument("--results-json", type=Path, default=REPO_ROOT / "ml/evaluation/results.json")
    args = parser.parse_args()
    if args.episodes_per_class < 30:
        parser.error("--episodes-per-class must be at least 30")

    artifact_dir = args.artifact_dir.resolve()
    if args.work_dir:
        work_dir = args.work_dir.resolve()
        work_dir.mkdir(parents=True, exist_ok=True)
        prepare(work_dir, artifact_dir, args)
    else:
        with tempfile.TemporaryDirectory(prefix="netsentinel-ml-") as temp:
            prepare(Path(temp), artifact_dir, args)


def prepare(work_dir: Path, artifact_dir: Path, args: argparse.Namespace) -> None:
    generated = work_dir / "generated"
    manifest = work_dir / "dataset-manifest.json"
    run([
        sys.executable, "ml/preprocessing/generate_dataset.py",
        "--episodes-per-class", str(args.episodes_per_class), "--seed", str(args.seed),
        "--out-dir", str(generated), "--manifest", str(manifest),
    ])
    command = [
        sys.executable, "ml/training/train_models.py",
        "--data", str(generated / "episodes.csv"), "--manifest", str(manifest),
        "--out-dir", str(artifact_dir), "--results-md", str(args.results_md.resolve()),
        "--results-json", str(args.results_json.resolve()), "--random-state", str(args.random_state),
    ]
    if args.model_version is not None:
        command.extend(["--model-version", args.model_version])
    run(command)


if __name__ == "__main__":
    main()
