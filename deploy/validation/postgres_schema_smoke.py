#!/usr/bin/env python3
"""Valida a V1 SQL em PostgreSQL local temporário; não configura o runtime da aplicação."""
from pathlib import Path
import json
import secrets
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BIN = Path('/usr/lib/postgresql/16/bin')
ARTIFACTS = ROOT / 'target/validation'
ARTIFACTS.mkdir(parents=True, exist_ok=True)
cluster = Path(tempfile.mkdtemp(prefix='noel-mel-pg-'))
socket = cluster / 'socket'
socket.mkdir()
port = str(55000 + secrets.randbelow(1000))
started = False

def run(*args, input=None):
    result = subprocess.run(args, input=input, text=True, capture_output=True, check=True)
    return result.stdout

try:
    run(str(BIN / 'initdb'), '-D', str(cluster / 'data'), '--username=noel_mel_test',
        '--auth-local=trust', '--auth-host=reject', '--encoding=UTF8', '--no-locale')
    run(str(BIN / 'pg_ctl'), '-D', str(cluster / 'data'), '-l', str(cluster / 'server.log'),
        '-o', f"-c listen_addresses='' -p {port} -k {socket} -c max_connections=10 -c shared_buffers=16MB", '-w', 'start')
    started = True
    schema = (ROOT / 'src/main/resources/db/migration/V1__initial_schema.sql').read_text()
    rows = []
    for number, (minimum, maximum) in enumerate([(None, None), ('0.01', None), (None, '50.50'),
                                                ('50', '50'), ('50', '100'), ('9999999999.99', '9999999999.99')], 1):
        a = 'NULL' if minimum is None else minimum
        b = 'NULL' if maximum is None else maximum
        rows.append(f"INSERT INTO secret_group(id,name,organizer_name,event_date,min_gift_amount,max_gift_amount,password_hash,status,created_at) VALUES ('00000000-0000-4000-8000-{number:012d}','Grupo fictício','Ana',CURRENT_DATE,{a},{b},'hash-sintetico','OPEN',CURRENT_TIMESTAMP);")
    checks = []
    for a, b, error in [('0', 'NULL', 'check_violation'), ('NULL', '0', 'check_violation'),
                        ('-1', 'NULL', 'check_violation'), ('NULL', '-1', 'check_violation'),
                        ('2', '1', 'check_violation'), ("'NaN'", 'NULL', 'check_violation'),
                        ('NULL', "'NaN'", 'check_violation'), ('10000000000', 'NULL', 'numeric_value_out_of_range')]:
        checks.append(f"""DO $$ BEGIN
          BEGIN
            INSERT INTO secret_group(id,name,organizer_name,event_date,min_gift_amount,max_gift_amount,password_hash,status,created_at)
            VALUES (gen_random_uuid(),'Inválido','Ana',CURRENT_DATE,{a},{b},'hash-sintetico','OPEN',CURRENT_TIMESTAMP);
            RAISE EXCEPTION 'Entrada inválida foi aceita';
          EXCEPTION WHEN {error} THEN NULL; END;
        END $$;""")
    sql = schema + '\n' + '\n'.join(rows + checks) + """
DO $$ BEGIN
  IF (SELECT count(*) FROM secret_group) <> 6 THEN RAISE EXCEPTION 'Contagem inesperada'; END IF;
  IF (SELECT count(*) FROM information_schema.columns WHERE table_name='secret_group'
      AND column_name IN ('min_gift_amount','max_gift_amount') AND data_type='numeric'
      AND numeric_precision=12 AND numeric_scale=2 AND is_nullable='YES') <> 2
      THEN RAISE EXCEPTION 'Tipo monetário incorreto'; END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='secret_group' AND column_name='gift_amount')
      THEN RAISE EXCEPTION 'Campo legado indevido'; END IF;
END $$;
UPDATE secret_group SET location=NULL,address=repeat('a',1000);
UPDATE secret_group SET location='Salão',address='Rua de teste, 10 — referência livre';
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM secret_group WHERE location<>'Salão' OR address<>'Rua de teste, 10 — referência livre')
      THEN RAISE EXCEPTION 'Endereço/local não persistidos'; END IF;
  BEGIN
    UPDATE secret_group SET address=repeat('a',1001);
    RAISE EXCEPTION 'Endereço excessivo aceito';
  EXCEPTION WHEN string_data_right_truncation THEN NULL; END;
END $$;
SELECT 'PASS: V1, 6 faixas válidas, 8 rejeições, NUMERIC(12,2), endereço/local e limite de endereço';
"""
    result = run(str(BIN / 'psql'), '-X', '-q', '-A', '-t', '--host='+str(socket), '--port='+port,
                 '--username=noel_mel_test', '--dbname=postgres', '-v', 'ON_ERROR_STOP=1', input=sql)
    (ARTIFACTS / 'mel-postgres-schema.log').write_text(result)
    version = run(str(BIN / 'psql'), '-X', '-A', '-t', '--host='+str(socket), '--port='+port,
                  '--username=noel_mel_test', '--dbname=postgres', '-c', 'SELECT version()').strip()
    (ARTIFACTS / 'mel-postgres-schema-result.json').write_text(json.dumps({
        'result': 'PASS', 'engine': version, 'tcp': False, 'validRanges': 6,
        'invalidValuesRejected': 8, 'runtimeChanged': False, 'flywayOnPostgresTested': False,
    }, indent=2)+'\n')
    print(result.strip())
finally:
    try:
        if started:
            run(str(BIN / 'pg_ctl'), '-D', str(cluster / 'data'), '-m', 'fast', '-w', 'stop')
    finally:
        shutil.rmtree(cluster)
        print('Cluster de teste exclusivo removido; nenhum banco existente foi acessado.')
