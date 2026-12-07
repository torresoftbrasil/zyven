# Produção e recuperação dos anexos

O backend grava cada anexo novo em `/srv/torresoft-data/zyven/storage/anexos/<UUID>.bin`.
O diretório é um bind mount privado do container; o banco guarda o UUID, SHA-256,
nome, tipo e vínculo com a tarefa ou subetapa. Anexos anteriores à migração V23
continuam legíveis no PostgreSQL. Os arquivos são imutáveis e não são apagados
imediatamente quando uma tarefa é excluída, para preservar recuperabilidade.

O timer `zyven-backup.timer` executa `backup.py` diariamente às 02:30 UTC. Cada
snapshot em `/var/backups/torresoft/zyven/<carimbo>/` contém:

- `banco.dump`: dump custom do PostgreSQL, inclusive anexos legados;
- `anexos/<UUID>.bin`: arquivos com chave estável;
- `anexos.jsonl`: índice com UUID, vínculo, nome, MIME, tamanho, data e SHA-256;
- `SHA256SUMS`: verificação de integridade de cada arquivo.

O script verifica o dump e os checksums antes de marcar o snapshot como pronto.
Enquanto `/etc/zyven/backup.json` não existir, o snapshot é apenas local. Para
enviar ao Drive, autorize um remote `drive` na conta desejada, crie sobre ele um
remote `crypt` próprio para o Zyven e salve configuração protegida, por exemplo:

```json
{"rclone_config":"/etc/zyven/rclone.conf","remote":"zyven-crypt:backups"}
```

Ambos os arquivos em `/etc/zyven` devem pertencer a root e ter permissão 600.
O script recusa um remote sem `crypt`, envia sem apagar snapshots anteriores e
confere o conteúdo baixando os bytes via `rclone check --download`. Guarde uma
cópia da configuração `crypt` e da chave de recuperação fora da VPS: sem ela,
o backup externo criptografado não pode ser lido após perda do servidor.

Para instalar o agendamento:

```bash
install -d -o 100 -g 101 -m 700 /srv/torresoft-data/zyven/storage/anexos
install -d -m 700 /var/backups/torresoft/zyven /etc/zyven
cp deploy/zyven-backup.service deploy/zyven-backup.timer /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now zyven-backup.timer
systemctl start zyven-backup.service
systemctl status zyven-backup.service --no-pager
```

Para recuperar em outra VPS, restaure o dump em um banco isolado, copie os
`<UUID>.bin` para o diretório persistente e confira `SHA256SUMS`. O campo
`chavearquivo` do banco aponta diretamente para o arquivo do mesmo UUID; o
manifesto permite reconstruir ou auditar o índice, inclusive os vínculos com
tarefas e subetapas. Só publique a instância restaurada após validar consultas e
downloads de anexos. Não coloque arquivos ou credenciais no Git.
