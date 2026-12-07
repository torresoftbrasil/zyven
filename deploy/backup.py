#!/usr/bin/env python3
"""Snapshot consistente do banco e dos anexos privados do Zyven."""

import configparser
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


REPO = Path('/opt/torresoft/apps/zyven')
BACKUPS = Path('/var/backups/torresoft/zyven')
ANEXOS = Path('/srv/torresoft-data/zyven/storage/anexos')
CONFIG = Path('/etc/zyven/backup.json')


def executar(args, **kwargs):
    return subprocess.run(args, cwd=REPO, check=True, **kwargs)


def banco(*args):
    return ['docker', 'compose', 'exec', '-T', 'db', 'sh', '-c',
            'exec ' + ' '.join(args)]


def sha256(caminho):
    resumo = hashlib.sha256()
    with caminho.open('rb') as arquivo:
        for bloco in iter(lambda: arquivo.read(1024 * 1024), b''):
            resumo.update(bloco)
    return resumo.hexdigest()


def configuracao_remota():
    if not CONFIG.exists():
        return None
    config = json.loads(CONFIG.read_text())
    arquivo = Path(config['rclone_config'])
    remoto = config['remote']
    nome = remoto.split(':', 1)[0]
    if not remoto.startswith(nome + ':') or '/' in nome or not arquivo.is_file():
        raise ValueError('Configuração remota inválida')
    ini = configparser.ConfigParser()
    ini.read(arquivo)
    if ini.get(nome, 'type', fallback='') != 'crypt':
        raise ValueError('O destino de backup deve usar rclone crypt')
    return arquivo, remoto.rstrip('/')


def main():
    os.umask(0o077)
    BACKUPS.mkdir(parents=True, exist_ok=True, mode=0o700)
    if not ANEXOS.is_dir():
        raise RuntimeError('Diretório persistente de anexos ausente')
    carimbo = dt.datetime.now(dt.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    destino = BACKUPS / carimbo
    with tempfile.TemporaryDirectory(prefix='.zyven-', dir=BACKUPS) as temporario:
        pasta = Path(temporario)
        dump = pasta / 'banco.dump'
        with dump.open('wb') as saida:
            executar(banco('pg_dump', '-U', '"$POSTGRES_USER"', '-d', '"$POSTGRES_DB"', '-Fc'),
                    stdin=subprocess.DEVNULL, stdout=saida)
        with dump.open('rb') as entrada:
            executar(['docker', 'compose', 'exec', '-T', 'db', 'pg_restore', '--list'],
                    stdin=entrada, stdout=subprocess.DEVNULL)
        consulta = "select row_to_json(d)::text from (select id, atividadeid, marcoid, exigenciaid, " \
                   "nome, tipo, tamanho, datacadastro, chavearquivo, sha256 " \
                   "from documentoimplantacao order by id) d"
        processo = executar(banco('psql', '-U', '"$POSTGRES_USER"', '-d', '"$POSTGRES_DB"',
                                  '-At', '-c', "'" + consulta + "'"),
                            stdin=subprocess.DEVNULL, capture_output=True, text=True)
        objetos = pasta / 'anexos'
        objetos.mkdir(mode=0o700)
        manifesto = pasta / 'anexos.jsonl'
        with manifesto.open('w', encoding='utf-8') as saida:
            for linha in processo.stdout.splitlines():
                item = json.loads(linha)
                chave = item['chavearquivo']
                if chave:
                    origem = ANEXOS / (chave + '.bin')
                    alvo = objetos / (chave + '.bin')
                    shutil.copyfile(origem, alvo)
                    if alvo.stat().st_size != item['tamanho'] or sha256(alvo) != item['sha256']:
                        raise RuntimeError('Anexo com integridade inválida: ' + chave)
                    item['armazenamento'] = 'arquivo'
                else:
                    item['armazenamento'] = 'banco_legado'
                saida.write(json.dumps(item, ensure_ascii=False) + '\n')
        # Arquivos órfãos são preservados: podem pertencer a um dump feito antes
        # de uma exclusão concorrente e ajudam na recuperação forense.
        for origem in ANEXOS.glob('*.bin'):
            alvo = objetos / origem.name
            if not alvo.exists():
                shutil.copyfile(origem, alvo)
        with (pasta / 'SHA256SUMS').open('w', encoding='ascii') as somas:
            for arquivo in sorted(pasta.rglob('*')):
                if arquivo.is_file() and arquivo.name != 'SHA256SUMS':
                    somas.write(f'{sha256(arquivo)}  {arquivo.relative_to(pasta)}\n')
        pasta.rename(destino)
    print('Backup local verificado:', destino, flush=True)
    remoto = configuracao_remota()
    if remoto is None:
        print('Envio externo pendente: configure /etc/zyven/backup.json', flush=True)
        return
    arquivo, raiz = remoto
    alvo = raiz + '/' + carimbo[:8] + '/' + carimbo
    prefixo = ['rclone', '--config', str(arquivo), '--retries', '3']
    executar(prefixo + ['copy', '--immutable', str(destino), alvo])
    executar(prefixo + ['check', '--download', str(destino), alvo])
    print('Backup criptografado enviado e verificado no Google Drive:', carimbo, flush=True)


if __name__ == '__main__':
    main()
