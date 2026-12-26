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
                "-o", f"-h 127.0.0.1 -p {port} -c jit=off -c unix_socket_directories=", "start", stdout=subprocess.DEVNULL, stdin=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            print(sql("select version(), lower('СУ');"))
            sql((root / "bootstrap.sql").read_text("utf8"))
            for migration in sorted((root.parent / "migrations").glob("*.sql")):
                if migration.name == "20261221000500_commit_review.sql":
                    # Populate the Stage 3.3 schema before testing the upgrade.
                    print(sql((root / "foundation.sql").read_text("utf8")))
                if migration.name == "20261222000700_rpc_request_claims.sql":
                    # Reproduce the managed project's missing schema grants on this disposable cluster.
                    sql("revoke usage on schema auth from lexi_review_writer, lexi_session_writer;")
                    assert sql("select has_schema_privilege('lexi_review_writer','auth','usage')") == "f"
                sql(migration.read_text("utf8"))
                print("Applied", migration.name, flush=True)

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
            print(sql((root / "review.sql").read_text("utf8")))
            print(sql((root / "finish.sql").read_text("utf8")))
            print(sql((root / "preferences.sql").read_text("utf8")))
            state = (root.parent / "checks" / "learning_preferences.sql").read_text("utf8")
            assert sql(state) == "public" + "|t" * 11, sql(state)
            # The rollback hides the table without losing rows and can be undone.
            count = "select count(*), max(server_revision) from {}.learning_preferences;"
            rows = sql(count.format("public"))
            assert rows.startswith("1|"), rows
            sql((root.parent / "rollback" / "20261227000800_learning_preferences.sql").read_text("utf8"))
            assert sql(state).startswith("rolled back|"), sql(state)
            assert sql(count.format("lexi_private")) == rows
            assert sql("select has_schema_privilege('authenticated','lexi_private','usage')") == "f"
            sql("alter table lexi_private.learning_preferences set schema public;")
            assert sql(state) == "public" + "|t" * 11 and sql(count.format("public")) == rows
            print("PASS preferences rollback")
            audit = sql((root.parent / "checks" / "rls_audit.sql").read_text("utf8"))
            assert len(audit.splitlines()) == 7 and all(line.endswith("|") for line in audit.splitlines()), audit
            print("PASS access audit")
            # Hold a word lock before stamp() would acquire owner_clock.
            with subprocess.Popen([str(bin_dir / "psql"), "-XqAt", "-v", "ON_ERROR_STOP=1"],
                                  env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as locker:
                locker.stdin.write(setup + "begin; select 1 from public.words where "
                                   "id='10000000-0000-0000-0000-000000000002' for update;\n")
                locker.stdin.flush()
                assert locker.stdout.readline().strip() == "1"
                sql(setup + "set statement_timeout='5s'; do $$ begin "
                    "perform public.commit_review('40000000-0000-0000-0000-000000000002',"
                    "'10000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000001',"
                    "'GOOD','2021-01-01Z',0); raise exception 'lock ignored'; "
                    "exception when sqlstate 'PT409' then null; end $$;")
                locker.communicate("rollback;\n",timeout=10)
                print("PASS parent contention")
            for replay in (False, True):
                suffix = 3 if replay else 4

                def review(event):
                    return ("select public.commit_review("
                            f"'40000000-0000-0000-0000-00000000000{event}',"
                            f"'10000000-0000-0000-0000-00000000000{suffix}',"
                            "'20000000-0000-0000-0000-000000000001','GOOD','2021-01-01Z',0);")

                with subprocess.Popen([str(bin_dir / "psql"), "-XqAt", "-v", "ON_ERROR_STOP=1"],
                                      env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as first_tx:
                    first_tx.stdin.write(setup + "begin;" + review(suffix) + "\n")
                    first_tx.stdin.flush()
                    original = first_tx.stdout.readline().strip()
                    assert original
                    with subprocess.Popen([str(bin_dir / "psql"), "-XqAt", "-v", "ON_ERROR_STOP=1",
                                           "-v", "VERBOSITY=verbose", "-c", setup + review(suffix if replay else 5)],
                                          env=dict(env, PGAPPNAME="lexi-review"), stdout=subprocess.PIPE,
                                          stderr=subprocess.PIPE, text=True) as second_tx:
                        try:
                            for _ in range(80):
                                if sql("select count(*) from pg_stat_activity where application_name='lexi-review' and wait_event_type='Lock'") == "1":
                                    break
                                time.sleep(0.05)
                            else:
                                raise AssertionError("review did not wait")
                            first_tx.communicate("commit;\n", timeout=20)
                            assert first_tx.returncode == 0
                            output, error = second_tx.communicate(timeout=20)
                            if replay:
                                assert second_tx.returncode == 0 and output.strip() == original, error
                            else:
                                assert second_tx.returncode and "PT409" in error, error
                        finally:
                            if second_tx.poll() is None:
                                second_tx.kill()
                    assert sql("select count(*),sum(earned_xp),max(correct_count) from public.review_history h "
                               "join public.word_progress p using(user_id,word_id) "
                               f"where word_id='10000000-0000-0000-0000-00000000000{suffix}'") == "1|10|1"
                    print("PASS concurrent review", "replay" if replay else "revision conflict")
        finally:
            command("pg_ctl", *ctl, "-m", "fast", "stop", stdout=subprocess.PIPE)


if __name__ == "__main__":
    run()
