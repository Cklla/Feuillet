-- Feuillet : tomes possédés d'une série de manga (collection), distincts des tomes lus.
--
-- Même montage que `feuillet.read_volume` : l'existence de la ligne suffit (un tome non possédé
-- n'a pas de ligne), un tome possédé peut ne pas être lu et inversement. Ne touche que le schéma
-- `feuillet` : rien dans `public`, `cartouche` ni `auth`, aucun droit existant, aucune table déjà
-- publiée en Realtime.
--
-- Retour arrière (à lancer à la main, après sauvegarde) :
--   alter publication supabase_realtime drop table feuillet.owned_volume;
--   drop table feuillet.owned_volume;

create table feuillet.owned_volume (
    book_id uuid not null,
    volume integer not null check (volume between 0 and 9999),
    user_id uuid not null default auth.uid(),
    -- Constante, jamais envoyée par le client : combinée à la clé étrangère ci-dessous, elle
    -- interdit un tome possédé pour un roman (et empêche de changer le type d'un livre qui en a).
    kind text not null default 'MANGA' check (kind = 'MANGA'),
    primary key (book_id, volume),
    -- Clé composite : un tome ne peut pas pointer vers le livre d'un autre compte. Supprimer le
    -- livre supprime ses tomes possédés.
    foreign key (book_id, user_id, kind) references feuillet.book (id, user_id, kind)
        on delete cascade
);

-- Les politiques filtrent sur `user_id` : même index que pour `read_volume`.
create index owned_volume_user_id_idx on feuillet.owned_volume (user_id);

alter table feuillet.owned_volume enable row level security;

create policy "tomes possédés : lecture de ses lignes" on feuillet.owned_volume
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy "tomes possédés : insertion de ses lignes" on feuillet.owned_volume
    for insert to authenticated
    with check (user_id = (select auth.uid()));

-- Pas de politique de modification : un tome possédé s'ajoute ou se retire, il ne change jamais.
create policy "tomes possédés : suppression de ses lignes" on feuillet.owned_volume
    for delete to authenticated
    using (user_id = (select auth.uid()));

-- Même principe que pour les autres tables : on repart de zéro avant d'accorder.
revoke all on feuillet.owned_volume from anon, authenticated;
grant select, insert, delete on feuillet.owned_volume to authenticated;

-- Realtime sert de simple signal « quelque chose a changé » (voir la migration du schéma).
alter publication supabase_realtime add table feuillet.owned_volume;
