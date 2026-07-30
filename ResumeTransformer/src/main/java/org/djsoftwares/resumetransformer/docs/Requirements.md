1. User will fill the user details from UI. Name, email, phone number, lkdn, github and experience.
2. From the UI tab "extract keywords", user will enter the job description and LLM will extract out the keywords from
   it.
3. From the UI tab "Make golden source of truth". In this user will select his name from dropdown and provide the
   company name,
   position and unpolished experience. User can enter multiple experiences. But the LLM call will be one by one for each
   experience.
   System will transform it into a polished, action oriented and impactful golden source of truth and if user confirms
   then save it to the db.
4. For this we will use ollama Gemma4:e4b
5. From the suggestion skills tab, user will select his name from dropdown and system will fetch the golden source

