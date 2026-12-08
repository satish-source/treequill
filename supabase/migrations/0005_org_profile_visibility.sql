-- Allow organization members to read display names/usernames of teammates in the same org
DROP POLICY IF EXISTS profiles_select_org_teammates ON public.profiles;
CREATE POLICY profiles_select_org_teammates ON public.profiles
  FOR SELECT USING (
    EXISTS (
      SELECT 1
      FROM public.org_members m_me
      JOIN public.org_members m_peer ON m_peer.organization_id = m_me.organization_id
      WHERE m_me.user_id = auth.uid()
        AND m_peer.user_id = public.profiles.id
    )
  );
