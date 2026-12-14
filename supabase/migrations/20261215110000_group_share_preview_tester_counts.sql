create or replace function private.betalink_get_group_share_preview(p_token text)
returns jsonb language plpgsql stable security definer set search_path=''
as $function$
declare result jsonb;
begin
 if p_token is null or p_token !~ '^[a-f0-9]{32}$' then raise exception 'Davet bağlantısı geçersiz.'; end if;
 select jsonb_build_object(
  'group_id',g.id,'name',g.name,'description',g.description,'is_private',g.is_private,
  'approved_members',(select count(*)::integer from public.group_members gm where gm.group_id=g.id and gm.member_role='member' and gm.status='approved'),
  'pending_members',(select count(*)::integer from public.group_members gm where gm.group_id=g.id and gm.member_role='member' and gm.status='pending')
 ) into result
 from public.group_share_links l join public.tester_groups g on g.id=l.group_id
 where l.token=p_token and l.is_active;
 if result is null then raise exception 'Bu davet bağlantısı iptal edilmiş veya geçerliliğini yitirmiş.'; end if;
 return result;
end;
$function$;