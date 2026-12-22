-- Dashboard SQL Editor. Read-only. No account data or function text returned.
select current_setting('server_version') as pg_version, p.proname,
       pg_get_function_arguments(p.oid) as arguments, pg_get_function_result(p.oid) as result,
       p.prosecdef as security_definer, p.proconfig as settings,
       'search_path=""' = any(p.proconfig) as empty_path,
       has_function_privilege('authenticated', p.oid, 'EXECUTE') as authenticated_access,
       has_function_privilege('anon', p.oid, 'EXECUTE') as anonymous_access,
       exists(select from aclexplode(coalesce(p.proacl,acldefault('f',p.proowner)))
              where grantee=0 and privilege_type='EXECUTE') as public_access,
       md5(btrim(replace(p.prosrc,chr(13),''), E' \n\t')) =
           case p.proname when 'commit_review' then '4260a595afaedf2900000bdeff94cbdb'
                          when 'finish_session' then 'a7c7efb36b0aa3e4345cfa8d3b2a9f82' end as body_matches,
       pg_get_userbyid(p.proowner) as owner_role
from pg_proc p
where p.pronamespace='public'::regnamespace and p.proname in ('commit_review','finish_session')
order by p.proname;
