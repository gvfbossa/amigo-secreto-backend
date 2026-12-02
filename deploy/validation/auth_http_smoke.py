#!/usr/bin/env python3
"""Contratos HTTP com JAR e H2 novos. Nenhum banco local/publicado é acessado."""
import http.cookies
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
ARTIFACTS = ROOT / 'target/validation'

class Client:
    def __init__(self, base):
        self.base = base
        self.cookies = {}
        self.csrf = None
        self.csrf_bootstraps = 0
        self.password = 'Synthetic!2026'

    def request(self, method, path, body=None, headers=None, protect=True):
        if method not in ('GET', 'OPTIONS', 'HEAD') and protect and self.csrf is None:
            status, _, csrf = self.request('GET', '/api/v1/auth/csrf')
            assert status == 200
            self.csrf = csrf['token']
            self.csrf_bootstraps += 1
        header = dict(headers or {})
        if self.cookies:
            header['Cookie'] = '; '.join(k+'='+v for k, v in self.cookies.items())
        if self.csrf and protect:
            header['X-CSRF-TOKEN'] = self.csrf
        data = None if body is None else json.dumps(body, ensure_ascii=True).encode()
        if data is not None:
            header['Content-Type'] = 'application/json'
        req = urllib.request.Request(self.base+path, data=data, method=method, headers=header)
        try:
            response = urllib.request.urlopen(req, timeout=20)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            for cookie in response.headers.get_all('Set-Cookie', []):
                parsed = http.cookies.SimpleCookie(); parsed.load(cookie)
                for name, value in parsed.items():
                    if value['max-age'] == '0':
                        self.cookies.pop(name, None)
                        if 'csrf' in name:
                            # Fail instead of silently hiding an unexpected rotation by bootstrapping again.
                            assert path in ('/api/v1/auth/register', '/api/v1/auth/login', '/api/v1/auth/logout') and response.status in (200, 201, 204), 'CSRF deleted outside a successful authentication transition'
                            self.csrf = None
                    else:
                        self.cookies[name] = value.value
            raw = response.read()
            try:
                content = json.loads(raw)
            except (ValueError, UnicodeDecodeError):
                content = None
            return response.status, response.headers, content

    def register(self, name, email):
        self.email = email
        return self.request('POST', '/api/v1/auth/register', {
            'name': name, 'email': email, 'password': self.password, 'passwordConfirmation': self.password})


def exercise(base):
    checks = []
    secrets = []
    def check(name, condition):
        if not condition:
            raise AssertionError(name)
        checks.append(name)
        print('OK:', name, flush=True)
    a, b, c, outsider = [Client(base) for _ in range(4)]
    check('missing CSRF rejected on register', a.request('POST', '/api/v1/auth/register', {}, protect=False)[0] == 403)
    for client, name in [(a, 'Ana'), (b, 'Bruna'), (c, 'Carlos'), (outsider, 'Davi')]:
        status, headers, response = client.register(name, name.lower()+'@example.test')
        check('register and immediate session '+name, status == 201 and response['user']['name'] == name and 'token' not in response)
        check('persistent HttpOnly host-only cookie '+name, any('session=' in h and 'HttpOnly' in h and 'Max-Age=' in h and 'Domain=' not in h for h in headers.get_all('Set-Cookie')))
        secrets.extend(client.cookies.values()); secrets.append(client.password)
    check('me validates session', a.request('GET', '/api/v1/auth/me')[0] == 200)
    response = a.request('POST', '/api/v1/groups', {'name': 'Natal fictício HTTP', 'eventDate': '2100-12-20', 'participate': True,
            'giftSuggestions': 'Livros', 'address': 'Endereço fictício', 'minGiftAmount': 50, 'maxGiftAmount': 100})
    check('atomic group plus owner participation', response[0] == 201 and response[2]['group']['participantCount'] == 1 and 'token' not in response[2]['organizerParticipant'])
    retained_csrf = a.csrf
    gid = response[2]['group']['id']; admin = '/api/v1/groups/'+gid+'/admin'; result = '/api/v1/groups/'+gid+'/result'
    pids = [response[2]['organizerParticipant']['id']]
    for client in [b, c]:
        response = client.request('POST', '/api/v1/groups/'+gid+'/participants', {'giftSuggestions': 'Chocolate'})
        check('authenticated join', response[0] == 201 and 'token' not in response[2]); pids.append(response[2]['id'])
    check('duplicate membership rejected', b.request('POST', '/api/v1/groups/'+gid+'/participants', {})[0] == 409)
    check('administration owner only', b.request('GET', admin)[0] == 403 and outsider.request('GET', admin)[0] == 403)
    check('no result for outsider', outsider.request('GET', result)[0] == 403)
    check('waiting state', a.request('GET', result)[2]['recipient'] is None)
    mine = a.request('GET', '/api/v1/me/groups')[2]
    check('owner participant appears in both lists', len(mine['administered']) == 1 and len(mine['participating']) == 1)
    restriction = a.request('POST', admin+'/restrictions', {'sourceId': pids[0], 'targetId': pids[1]})[2]['id']
    a.request('POST', admin+'/restrictions', {'sourceId': pids[0], 'targetId': pids[2]})
    check('impossible draw rolls back', a.request('POST', admin+'/draw')[0] == 409 and a.request('GET', result)[2]['recipient'] is None)
    check('remove restriction', a.request('DELETE', admin+'/restrictions/'+str(restriction))[0] == 204)
    check('draw completes without assignments in response', a.request('POST', admin+'/draw')[2]['status'] == 'DRAWN')
    recipient = a.request('GET', result)[2]['recipient']
    check('private result contains only own recipient', recipient['name'] == 'Bruna' and 'id' not in recipient)
    check('substitutive event update after draw', a.request('PUT', admin, {'name': 'Natal atualizado', 'eventDate': '2100-12-20', 'address': 'Novo endereço'})[0] == 200)
    after = a.request('GET', result)[2]
    check('event update preserves matching and clears omitted optional bounds', after['recipient'] == recipient and after['event']['minGiftAmount'] is None)
    check('participant list exposes no email/hash/session/result', all(word not in json.dumps(a.request('GET', admin+'/participants')[2]) for word in ['email', 'Hash', 'token', 'recipient']))
    check('legacy endpoint absent', a.request('GET', '/api/v1/me/result')[0] == 404)
    check('admin manual signup removed', a.request('POST', admin+'/participants', {})[0] == 405)
    check('CSRF required with session', a.request('PUT', admin, {}, protect=False)[0] == 403)
    check('same masked CSRF reused for reads and all business mutations without new bootstrap',
          a.csrf == retained_csrf and a.csrf_bootstraps == 2)
    old = dict(a.cookies)
    check('login rotates session', a.request('POST', '/api/v1/auth/login', {'email': a.email.upper(), 'password': a.password})[0] == 200 and a.cookies != old)
    retired = Client(base); retired.cookies = old
    check('previous session revoked', retired.request('GET', '/api/v1/auth/me')[0] == 401)
    check('logout server revocation', b.request('POST', '/api/v1/auth/logout')[0] == 204 and b.request('GET', '/api/v1/auth/me')[0] == 401)
    secrets.extend(a.cookies.values())
    return checks, a, gid, secrets


def main():
    ARTIFACTS.mkdir(parents=True, exist_ok=True)
    with socket.socket() as s:
        s.bind(('127.0.0.1', 0)); port = s.getsockname()[1]
    with tempfile.TemporaryDirectory(prefix='auth-h2-', dir=ARTIFACTS) as folder:
        environment = dict(os.environ)
        for key in ['SPRING_PROFILES_ACTIVE', 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'CORS_ORIGINS', 'COOKIE_SECURE', 'TRUSTED_PROXY_IPS', 'JAVA_TOOL_OPTIONS']:
            environment.pop(key, None)
        cmd = ['java', '-jar', str(ROOT/'target/amigo-secreto-1.0.0.jar'), '--server.address=127.0.0.1', '--server.port='+str(port),
               '--spring.datasource.url=jdbc:h2:file:'+folder+'/fresh;DB_CLOSE_ON_EXIT=FALSE', '--spring.datasource.username=sa', '--spring.datasource.password=',
               '--app.public-rate.register-limit=100', '--app.login-max-attempts=100']
        base = 'http://127.0.0.1:'+str(port)
        log_path = ARTIFACTS/'auth-jar-smoke.log'
        def start(stream):
            process = subprocess.Popen(cmd, cwd=ROOT, env=environment, stdout=stream, stderr=subprocess.STDOUT)
            for _ in range(180):
                if process.poll() is not None:
                    raise RuntimeError('JAR ended during startup; inspect local log')
                try:
                    if Client(base).request('GET', '/actuator/health')[0] == 200:
                        return process
                except (OSError, urllib.error.URLError):
                    pass
                time.sleep(.5)
            process.terminate(); process.wait(20); raise RuntimeError('JAR startup timeout')
        with log_path.open('w') as stream:
            process = start(stream)
            try:
                check_list, account, gid, secret_values = exercise(base)
                status, _, spec = Client(base).request('GET', '/v3/api-docs')
                assert status == 200
                spec['servers'] = [{'url': '/', 'description': 'Origem da API; caminhos incluem /api/v1'}]
                (ROOT/'openapi.json').write_text(json.dumps(spec, ensure_ascii=False, indent=2)+'\n')
                check_list.append('OpenAPI exported from running final JAR')
            finally:
                process.terminate(); process.wait(30)
            process = start(stream)
            try:
                assert account.request('GET', '/api/v1/auth/me')[0] == 200
                assert account.request('GET', '/api/v1/groups/'+gid)[2]['name'] == 'Natal atualizado'
                check_list.append('user session and group persist across JAR restart')
            finally:
                process.terminate(); process.wait(30)
        logs = log_path.read_text()
        assert 'Successfully applied 1 migration' in logs and 'No migration necessary' in logs
        assert all(secret not in logs for secret in secret_values)
        check_list.extend(['fresh Flyway and restart validation', 'no test credentials in application logs'])
        (ARTIFACTS/'auth-http-result.json').write_text(json.dumps({'result': 'PASS', 'checks': check_list}, indent=2)+'\n')
        print('PASS:', len(check_list), 'HTTP/JAR checks; disposable H2 removed')

if __name__ == '__main__':
    main()
