"""Run only against a new disposable cluster. No project credentials or existing databases."""
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time

root = Path(__file__).resolve().parent
bin_dir = Path(os.environ["PG_BIN"]) if "PG_BIN" in os.environ else Path(shutil.which("initdb")).parent


def run():
    with tempfile.TemporaryDirectory(prefix="lexi-pg-") as temp:
        work = Path(temp)
        data = work / "data"
        password = secrets.token_urlsafe(32)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = str(sock.getsockname()[1])
        # Do not inherit a connection target or credentials from the developer shell.
        env = {k: v for k, v in os.environ.items() if not k.upper().startswith("PG")}
        env.update(PGHOST="127.0.0.1", PGPORT=port, PGUSER="postgres",
                   PGPASSWORD=password, PGDATABASE="postgres", PGCLIENTENCODING="UTF8")

        def command(tool, *args, **kwargs):
            return subprocess.run([str(bin_dir / tool), *args], env=env, check=True, **kwargs)

        def sql(text):
            return command("psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-f", "-",
                           input=text, encoding="utf8", stdout=subprocess.PIPE).stdout.strip()

        pwfile = work / "password"
        pwfile.write_text(password + "\n", encoding="ascii")
        command("initdb", "--no-sync", "-D", str(data), "-U", "postgres", "-E", "UTF8", "--locale=C", "--locale-provider=icu", "--icu-locale=und",
                "--auth=scram-sha-256", "--pwfile=" + str(pwfile), stdout=subprocess.PIPE)
        pwfile.unlink()
        ctl = ("-D", str(data), "-w")
        command("pg_ctl", *ctl, "-l", str(work / "server.log"),
                "-o", f"-h 127.0.0.1 -p {port} -c jit=off", "start", stdout=subprocess.DEVNULL, stdin=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            print(sql("select version(), lower('СУ');"))
            sql((root / "bootstrap.sql").read_text("utf8"))
            for migration in sorted((root.parent / "migrations").glob("*.sql")):
                sql(migration.read_text("utf8"))
                print("Applied", migration.name, flush=True)
            print(sql((root / "foundation.sql").read_text("utf8")))
            # The writer holds a transaction open after stamping a profile.
            owner = "00000000-0000-0000-0000-000000000001"
            setup = f"set role authenticated; set request.jwt.claim.sub='{owner}';"
            writer = subprocess.Popen([str(bin_dir / "psql"), "-XqAt", "-v", "ON_ERROR_STOP=1"],
                                      env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
            try:
                writer.stdin.write(setup + "begin; update public.user_profiles set display_name='A2' returning server_revision;\n")
                writer.stdin.flush()
                first = int(writer.stdout.readline())
                blocked = subprocess.Popen([str(bin_dir / "psql"), "-XqAt", "-v", "ON_ERROR_STOP=1",
                    "-c", setup + "update public.user_settings set daily_review_goal=20 returning server_revision;"],
                    env=dict(env, PGAPPNAME="lexi-second"), stdout=subprocess.PIPE, text=True)
                try:
                    for _ in range(100):
                        if sql("select count(*) from pg_stat_activity where application_name='lexi-second' and wait_event_type='Lock';") == "1":
                            break
                        time.sleep(0.05)
                    else:
                        raise AssertionError("expected second writer to block")
                    writer.communicate("commit;\n", timeout=10)
                    second = int(blocked.communicate(timeout=10)[0])
                    if writer.returncode or blocked.returncode or second != first + 1:
                        raise AssertionError("revision order")
                    print("PASS concurrent transactions", first, second)
                finally:
                    if blocked.poll() is None:
                        blocked.kill()
                        blocked.wait()
            finally:
                if writer.poll() is None:
                    writer.kill()
                    writer.wait()
        finally:
            command("pg_ctl", *ctl, "-m", "fast", "stop", stdout=subprocess.PIPE)


if __name__ == "__main__":
    run()
