"""Verify and archive a uniquely versioned engine without replacing the live JAR."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

REPO = Path(__file__).resolve().parents[1]


def archive(version, repo=REPO):
    artifact = repo / 'target' / f'build-{version}' / f'ScorpionChess-{version}.jar'
    destination = repo / 'releases' / artifact.name
    if destination.exists():
        raise FileExistsError('Release already exists; increment the version instead of overwriting it')
    with zipfile.ZipFile(artifact) as jar:
        manifest = jar.read('META-INF/MANIFEST.MF').decode('utf-8')
        if f'Implementation-Version: {version}\r\n' not in manifest and f'Implementation-Version: {version}\n' not in manifest:
            raise ValueError('JAR manifest does not match its release version')
    java = Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')
    result = subprocess.run([str(java), '-Djava.awt.headless=true', '-jar', str(artifact), '--uci'],
                            input='uci\nquit\n', text=True, capture_output=True, timeout=20, check=True)
    if f'id name ScorpionChess {version}' not in result.stdout.splitlines():
        raise ValueError('UCI engine identity does not match release version')
    destination.parent.mkdir(exist_ok=True)
    with artifact.open('rb') as source, destination.open('xb') as target:
        shutil.copyfileobj(source, target)
    commit = subprocess.check_output(['git', '-C', str(repo), 'rev-parse', 'HEAD'], text=True).strip()
    dirty = subprocess.check_output(['git', '-C', str(repo), 'diff', '--name-only'], text=True).splitlines()
    provenance = dict(version=version, jar=destination.name, sha256=hashlib.sha256(destination.read_bytes()).hexdigest(),
                      checkout_commit=commit, dirty_paths=dirty,
                      configuration_sha256={p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                                            for p in (repo / 'src/main/java/engine/config').glob('*.java')})
    destination.with_suffix('.json').write_text(json.dumps(provenance, indent=2), encoding='utf-8')
    return destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--version', required=True, help='New release identity, e.g. 1.1.0')
    args = parser.parse_args()
    if not re.fullmatch(r'\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?', args.version):
        parser.error('Use a semantic version with numeric major.minor.patch')
    if (REPO / 'releases' / f'ScorpionChess-{args.version}.jar').exists():
        parser.error('Release already exists; choose a new version')
    wrapper = REPO / ('mvnw.cmd' if os.name == 'nt' else 'mvnw')
    command = (['cmd.exe', '/d', '/c', str(wrapper)] if os.name == 'nt' else ['sh', str(wrapper)])
    subprocess.run(command + [f'-Drevision={args.version}', '-DargLine=-Djava.awt.headless=true', 'verify'], cwd=REPO, check=True)
    print(archive(args.version))


if __name__ == '__main__':
    main()
