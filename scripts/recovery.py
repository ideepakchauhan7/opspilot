"""Backup both databases, or restore a verified backup into empty PostgreSQL targets."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
from contextlib import ExitStack


def docker(*args, **kwargs):
    return subprocess.run(['docker', *args], check=True, **kwargs)


def container(value):
    if not re.fullmatch('[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}', value):
        raise ValueError('Use a Docker container ID or name')
    return value


def db(container_id, program, *args, **kwargs):
    # Variables are expanded only inside the database container, never printed by this script.
    command = 'exec ' + program + ' --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" "$@"'
    return docker('exec', '-i', container_id, 'sh', '-c', command, 'recovery', *args, **kwargs)


def digest(path):
    result = hashlib.sha256()
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1024 * 1024), b''):
            result.update(block)
    return result.hexdigest()


def backup(directory, app, identity, writers):
    if len(set([app, identity, *writers])) != 4:
        raise ValueError('Provide two distinct database containers and two distinct writer containers')
    # Check writers before creating output. Refuse a partial or ambiguous quiesce operation.
    for writer in writers:
        info = docker('inspect', '--format', '{{.State.Running}} {{.HostConfig.AutoRemove}}', writer,
                      capture_output=True, text=True).stdout.strip()
        if info != 'true false':
            raise ValueError('Writer must be running and must not use Docker auto-remove: ' + writer)
    directory.mkdir(mode=0o700)
    with ExitStack() as stopped:
        for writer in writers:
            docker('stop', '--time', '45', writer, stdout=subprocess.DEVNULL)
            stopped.callback(docker, 'start', writer, stdout=subprocess.DEVNULL)
        hashes = {}
        for name, target in [('application.dump', app), ('identity.dump', identity)]:
            path = directory / name
            with path.open('xb') as stream:
                path.chmod(0o600)
                db(target, 'pg_dump', '--format=custom', '--no-owner', '--no-acl', stdout=stream)
            hashes[name] = digest(path)
        manifest = directory / 'backup.json'
        with manifest.open('x') as stream:
            manifest.chmod(0o600)
            json.dump({'format': 1, 'files': hashes}, stream, indent=2)
    return directory


def restore(directory, app, identity):
    if app == identity:
        raise ValueError('Restore requires two distinct databases')
    manifest = json.loads((directory / 'backup.json').read_text())
    names = ['application.dump', 'identity.dump']
    if manifest.get('format') != 1 or set(manifest['files']) != set(names):
        raise ValueError('Invalid backup manifest')
    # Check both archives before changing either database.
    for name in names:
        path = directory / name
        if path.is_symlink() or digest(path) != manifest['files'][name]:
            raise ValueError('Backup checksum mismatch: ' + name)
    for name, target in zip(names, [app, identity]):
        empty = db(target, 'psql', '-At', '-v', 'ON_ERROR_STOP=1', '-c',
                   "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace "
                   "WHERE n.nspname NOT IN ('pg_catalog','information_schema') "
                   "AND n.nspname NOT LIKE 'pg_toast%' AND c.relkind IN ('r','p','v','m','S','f')",
                   capture_output=True, text=True).stdout.strip()
        if empty != '0':
            raise ValueError('Restore target contains user objects: ' + target)
        with (directory / name).open('rb') as stream:
            docker('exec', '-i', target, 'pg_restore', '--list', stdin=stream, stdout=subprocess.DEVNULL)
    for name, target in zip(names, [app, identity]):
        with (directory / name).open('rb') as stream:
            db(target, 'pg_restore', '--single-transaction', '--exit-on-error', '--no-owner', '--no-acl', stdin=stream)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['backup', 'restore'])
    parser.add_argument('--directory', required=True, type=Path)
    parser.add_argument('--application-db', required=True, type=container)
    parser.add_argument('--identity-db', required=True, type=container)
    parser.add_argument('--backend', type=container)
    parser.add_argument('--keycloak', type=container)
    parser.add_argument('--stop-writers', action='store_true', help='Accept brief downtime while backing up')
    args = parser.parse_args()
    if args.action == 'backup':
        if not args.stop_writers or not args.backend or not args.keycloak:
            parser.error('Backup requires --backend, --keycloak and --stop-writers')
        backup(args.directory, args.application_db, args.identity_db, [args.backend, args.keycloak])
    else:
        restore(args.directory, args.application_db, args.identity_db)
    print('Completed ' + args.action)


if __name__ == '__main__':
    main()
