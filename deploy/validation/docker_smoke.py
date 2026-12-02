#!/usr/bin/env python3
"""Validação local isolada. Não publica imagem nem usa recursos de outros projetos."""
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
ARTIFACTS = ROOT / 'target/validation'
ARTIFACTS.mkdir(parents=True, exist_ok=True)
PROJECT = 'amigo-deploy-validation-' + secrets.token_hex(4)
IMAGE = 'amigo-secreto-deploy-validation:local'
ENV_FILE = ARTIFACTS / (PROJECT + '.env')
RESULT = ARTIFACTS / 'docker-smoke-result.json'
checks = []
restore_volume = None
RESULT.unlink(missing_ok=True)
with socket.socket() as listener:
    listener.bind(('127.0.0.1', 0))
    port = listener.getsockname()[1]
values = {
    'DOCKER_IMAGE': IMAGE.rsplit(':', 1)[0], 'IMAGE_TAG': 'local', 'HOST_PORT': str(port),
    'SPRING_PROFILES_ACTIVE': 'container', 'CORS_ORIGINS': 'https://frontend.example',
    'TRUSTED_PROXY_IPS': '192.0.2.1', 'DB_USERNAME': 'smoke_test',
    'DB_PASSWORD': secrets.token_hex(24), 'GROUP_CREATE_LIMIT': '2',
    'PARTICIPANT_JOIN_LIMIT': '240', 'INDIVIDUAL_RESULT_LIMIT': '2',
}
# Variáveis de shell não devem sobrescrever o arquivo de ambiente isolado.
environment = {k: v for k, v in os.environ.items() if k not in {
    *values, 'JAVA_TOOL_OPTIONS', 'ADMIN_SESSION_HOURS', 'LOGIN_MAX_ATTEMPTS',
    'LOGIN_WINDOW_SECONDS', 'PUBLIC_RATE_WINDOW_SECONDS', 'COMPOSE_FILE',
    'COMPOSE_PROJECT_NAME', 'COMPOSE_PROFILES', 'COMPOSE_ENV_FILES'}}

def run(*args):
    result = subprocess.run(args, cwd=ROOT, env=environment, text=True,
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        print(result.stderr, flush=True)
        result.check_returncode()
    return result.stdout

def compose(*args):
    return run('docker', 'compose', '--env-file', str(ENV_FILE), '-f', 'docker-compose.yml', '-p', PROJECT, *args)

def write_env():
    ENV_FILE.write_text(''.join(f'{key}={value}\n' for key, value in values.items()))
    ENV_FILE.chmod(0o600)

def request(method, path, body=None, headers=None):
    headers = headers or {}
    data = None if body is None else json.dumps(body).encode()
    if data is not None:
        headers['Content-Type'] = 'application/json'
    req = urllib.request.Request(f'http://127.0.0.1:{port}'+path, data=data, method=method, headers=headers)
    try:
        response = urllib.request.urlopen(req, timeout=15)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        content = response.read()
        try:
            content = json.loads(content)
        except (json.JSONDecodeError, UnicodeDecodeError):
            pass
        return response.status, response.headers, content

def check(name, condition):
    if not condition:
        raise AssertionError(name)
    checks.append(name)
    print('OK:', name, flush=True)

try:
    write_env()
    compose('config', '--quiet')
    compose('create')
    gateway = json.loads(run('docker', 'network', 'inspect', PROJECT+'_backend'))[0]['IPAM']['Config'][0]['Gateway']
    values['TRUSTED_PROXY_IPS'] = gateway
    write_env()
    compose('run', '--rm', '--no-deps', '-T', '--entrypoint', 'sh', 'backend', '-c',
            'test ! -e /app/data/amigo-secreto.mv.db')
    check('volume starts without a database', True)
    compose('up', '-d', '--wait', '--wait-timeout', '180')
    cid = compose('ps', '-q', 'backend').strip()
    inspected = json.loads(run('docker', 'inspect', cid))[0]
    check('healthcheck healthy', inspected['State']['Health']['Status'] == 'healthy')
    binding = inspected['NetworkSettings']['Ports']['8080/tcp']
    check('host port bound exclusively to loopback', binding == [{'HostIp': '127.0.0.1', 'HostPort': str(port)}])
    check('non-root UID', compose('exec', '-T', 'backend', 'id', '-u').strip() == '10001')
    compose('exec', '-T', 'backend', 'sh', '-c',
            'test -w /app/data && test ! -e /app/src && test ! -e /app/.env && test ! -e /app/data/local.mv.db && command -v curl && command -v tar')
    check('writable data and health/backup commands present', True)
    status, _, health = request('GET', '/actuator/health')
    check('minimal database health', status == 200 and health == {'status': 'UP'})
    logs = compose('logs', '--no-color', 'backend')
    (ARTIFACTS / 'docker-first-start.log').write_text(logs)
    check('Flyway migrates empty database', '<< Empty Schema >>' in logs and 'Successfully applied 1 migration' in logs)
    for path in ['/v3/api-docs', '/swagger-ui/index.html']:
        check('documentation unavailable: '+path, request('GET', path)[0] == 404)
    check('internal endpoint unavailable', request('GET', '/actuator/env')[0] == 401)
    status, headers, _ = request('OPTIONS', '/api/v1/groups', headers={
        'Origin': 'https://frontend.example', 'Access-Control-Request-Method': 'POST',
        'Access-Control-Request-Headers': 'Authorization,Content-Type,Accept'})
    check('authorized preflight', status == 200 and headers.get('Access-Control-Allow-Origin') == 'https://frontend.example')
    check('unauthorized preflight', request('OPTIONS', '/api/v1/groups', headers={
        'Origin': 'https://evil.example', 'Access-Control-Request-Method': 'POST'})[0] == 403)
    payload = {'name': 'Grupo fictício de validação Docker', 'organizerName': 'Teste',
               'eventDate': '2100-12-20', 'minGiftAmount': 50, 'maxGiftAmount': 100, 'adminPassword': 'Synthetic-test-only-123'}
    status, _, group = request('POST', '/api/v1/groups', payload)
    check('create synthetic group', status == 201)
    group_id = group['group']['id']
    status, _, session = request('POST', '/api/v1/groups/'+group_id+'/admin/sessions', {'password': payload['adminPassword']})
    check('administrative login', status == 201)
    status, _, participant = request('POST', '/api/v1/groups/'+group_id+'/participants', {'name': 'Pessoa de teste'})
    check('synthetic participant', status == 201)
    # Host -> gateway: headers encaminhados influenciam protocolo/IP apenas se o gateway foi autorizado.
    status, headers, _ = request('GET', '/actuator/health', headers={'X-Forwarded-Proto': 'https'})
    check('Docker gateway matches trusted TCP peer and HTTPS', status == 200 and headers.get('Strict-Transport-Security') is not None)
    for address in ['198.51.100.10', '198.51.100.11']:
        for _ in range(2):
            check('individual quota permits distinct proxy client '+address,
                  request('GET', '/api/v1/me/result', headers={'X-Forwarded-For': address})[0] == 401)
        status, headers, body = request('GET', '/api/v1/me/result', headers={
            'X-Forwarded-For': address, 'Origin': 'https://frontend.example'})
        check('quota rejects excess for '+address, status == 429 and headers.get('Retry-After') == '900'
              and body['code'] == 'RATE_LIMITED' and 'Retry-After' in headers.get('Access-Control-Expose-Headers', ''))
    old_id = cid
    compose('up', '-d', '--no-deps', '--force-recreate', '--wait', '--wait-timeout', '180', 'backend')
    check('container actually recreated', compose('ps', '-q', 'backend').strip() != old_id)
    status, _, persisted = request('GET', '/api/v1/groups/'+group_id)
    check('group persists after recreation', status == 200 and persisted['id'] == group_id and persisted['participantCount'] == 1)
    status, _, _ = request('GET', '/api/v1/groups/'+group_id+'/admin', headers={'Authorization': 'Bearer '+session['accessToken']})
    check('administrative session persists', status == 200)
    status, _, _ = request('GET', '/api/v1/me/result', headers={'Authorization': 'Bearer '+participant['token']})
    check('individual credential persists', status == 200)
    logs = compose('logs', '--no-color', 'backend')
    (ARTIFACTS / 'docker-recreated.log').write_text(logs)
    check('Flyway validates existing schema', 'Successfully validated 1 migration' in logs and 'No migration necessary' in logs)
    # Testa o procedimento de backup/restauração, sempre com o backend parado.
    compose('stop', 'backend')
    archive = ARTIFACTS / 'docker-smoke-backup.tar.gz'
    backup_command = ['docker', 'compose', '--env-file', str(ENV_FILE), '-f', 'docker-compose.yml', '-p', PROJECT,
                      'run', '--rm', '--no-deps', '-T', '--entrypoint', 'tar', 'backend', '-C', '/app/data', '-czf', '-', '.']
    with archive.open('wb') as stream:
        subprocess.run(backup_command, cwd=ROOT, env=environment, check=True, stdout=stream, stderr=subprocess.PIPE)
    archive.chmod(0o600)
    import tarfile
    with tarfile.open(archive) as backup:
        check('consistent stopped-database backup', './amigo-secreto.mv.db' in backup.getnames())
    restore_volume = PROJECT+'_restore'
    run('docker', 'volume', 'create', '--label', 'amigo.validation='+PROJECT, restore_volume)
    with archive.open('rb') as stream:
        subprocess.run(['docker', 'run', '--rm', '-i', '--user', '10001:10001', '--entrypoint', 'tar',
                        '--mount', 'type=volume,source='+restore_volume+',target=/app/data', IMAGE,
                        '-C', '/app/data', '-xzf', '-'], cwd=ROOT, env=environment, check=True,
                       stdin=stream, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    override = ARTIFACTS / (PROJECT+'-restore.yml')
    override.write_text('volumes:\n  h2-data:\n    external: true\n    name: '+restore_volume+'\n')
    compose_args = ['docker', 'compose', '--env-file', str(ENV_FILE), '-f', str(ROOT/'docker-compose.yml'),
                    '-f', str(override), '-p', PROJECT]
    run(*compose_args, 'up', '-d', '--wait', '--wait-timeout', '180', 'backend')
    status, _, persisted = request('GET', '/api/v1/groups/'+group_id)
    check('restored database contains group and participant', status == 200 and persisted['participantCount'] == 1)
    run(*compose_args, 'down', '--timeout', '30')
    run('docker', 'volume', 'rm', restore_volume)
    restore_volume = None
    RESULT.write_text(json.dumps({'project': PROJECT, 'checks': checks, 'result': 'PASS'}, indent=2)+'\n')
    print('PASS:', len(checks), 'checks; resources isolated to', PROJECT)
finally:
    # Só recursos criados por este script e identificados pelo projeto aleatório.
    try:
        compose('down', '--volumes', '--timeout', '30')
        if restore_volume is not None:
            run('docker', 'volume', 'rm', restore_volume)
        print('Temporary Compose resources removed:', PROJECT, flush=True)
    finally:
        if ENV_FILE.exists():
            ENV_FILE.unlink()
