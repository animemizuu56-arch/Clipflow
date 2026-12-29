// Public browser configuration: publishable keys are designed for client-side use.
// Never place a Supabase secret or service_role key in this file.
(function(){
  const url = "https://ywntfkkkghdzkgzpswch.supabase.co";
  const publishableKey = "sb_publishable_1yhaonpIetTL3A8z7Qs6lg_IyXC3T-e";
  if (!window.supabase || !window.supabase.createClient) {
    console.error("Supabase JS SDK did not load.");
    return;
  }
  window.clipflowSupabase = window.supabase.createClient(url, publishableKey, {
    auth: { persistSession: true, autoRefreshToken: true, detectSessionInUrl: true }
  });
})();
