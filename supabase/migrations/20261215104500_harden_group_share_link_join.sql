create or replace function private.betalink_create_group_share_link(p_group_id uuid)
returns text language plpgsql security definer set search_path=''
as $function$
declare uid uuid:=auth.uid(); grp public.tester_groups%rowtype; share_token text;
begin
 if uid is null then raise exception 'Oturum gerekli.'; end if;
 select * into grp from public.tester_groups where id=p_group_id for update;
 if not found or grp.created_by<>uid then raise exception 'Yalnızca kendi grubun için davet bağlantısı oluşturabilirsin.'; end if;
 select token into share_token from public.group_share_links where group_id=p_group_id and created_by=uid and is_active limit 1;
 if share_token is not null then return share_token; end if;
 insert into public.group_share_links(group_id,created_by) values(p_group_id,uid) returning token into share_token;
 return share_token;
end;
$function$;

create or replace function private.betalink_join_group_by_share_token(p_token text)
returns text language plpgsql security definer set search_path=''
as $function$
declare uid uuid:=auth.uid(); group_uuid uuid; grp public.tester_groups%rowtype; wallet public.betalink_wallets%rowtype;
begin
 if uid is null then raise exception 'Oturum gerekli.'; end if;
 select l.group_id into group_uuid from public.group_share_links l where l.token=p_token and l.is_active for update;
 if group_uuid is null then raise exception 'Bu davet bağlantısı artık geçerli değil.'; end if;
 select * into grp from public.tester_groups where id=group_uuid for update;
 if not found then raise exception 'Grup artık mevcut değil.'; end if;
 if grp.created_by=uid then raise exception 'Kendi grubuna zaten sahipsin.'; end if;
 if exists(select 1 from public.group_members where group_id=group_uuid and user_id=uid and status in ('approved','pending')) then raise exception 'Bu gruba zaten katılmışsın.'; end if;
 if exists(select 1 from public.group_members where group_id=group_uuid and user_id=uid) then raise exception 'Bu gruptaki üyeliğin daha önce kaldırılmış. Yeniden katılmak için grup sahibiyle iletişime geç.'; end if;
 if exists(select 1 from public.blocked_users b where (b.blocker_id=uid and b.blocked_id=grp.created_by) or (b.blocker_id=grp.created_by and b.blocked_id=uid)) then raise exception 'Bu gruba şu anda katılamazsın.'; end if;
 insert into public.betalink_wallets(user_id) values(uid) on conflict(user_id) do nothing;
 select * into wallet from public.betalink_wallets where user_id=uid for update;
 if wallet.balance<5 then raise exception 'Gruba katılmak için 5 BetaPuan gerekli. Mevcut bakiyen: %',wallet.balance; end if;
 insert into public.group_members(group_id,user_id,member_role,status) values(group_uuid,uid,'member','approved');
 update public.betalink_wallets set balance=balance-5,updated_at=now() where user_id=uid;
 insert into public.betalink_wallet_ledger(user_id,amount,entry_type,description,group_id) values(uid,-5,'group_join','Paylaşılan davet bağlantısıyla gruba katılım',group_uuid);
 return 'approved';
end;
$function$;
