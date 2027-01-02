"""Patch the pinned ProfileActivity in place. Keep its actual header, scroll and list adapter."""
def integrate(target, connection, replace, section):
    profile=target/'ProfileActivity.java'
    shared=target/'Components/SharedMediaLayout.java'
    def patch(old,new):
        assert profile.read_text().count(old)==1,old
        replace(profile,old,new)
    def begin(signature,addition):
        patch(signature,signature+'\n        '+addition)

    # No account requests can be serialized or submitted to native Telegram code.
    def inert(signature,end):
        line=next(s for s in connection.read_text().splitlines() if s.startswith(signature))
        section(connection,line,end,line+'\n        // Local archive only.')
    inert('    private void sendRequestInternal(', '\n    }\n\n    private final ConcurrentHashMap<Integer, RequestCallbacks>')
    inert('    public void init(int version,','\n    }\n\n    public static void setLangCode')
    for token in ['native_init(', 'native_sendRequest(']:
        assert connection.read_text().count(token)==1  # JNI declaration only

    patch('    public ProfileActivity(Bundle args) {','''    private ArchiveProfile local;
    public boolean isArchiveProfile() { return local != null; }
    static ProfileActivity forArchive(ArchiveProfile model) {
        Bundle args = new Bundle();
        args.putLong("chat_id", model.chat.id);
        ProfileActivity screen = new ProfileActivity(args);
        screen.local = model;
        return screen;
    }

    public ProfileActivity(Bundle args) {''')
    patch('''        if (userId != 0) {
            dialogId = arguments.getLong("dialog_id", 0);''','''        if (local != null) {
            currentChat = local.chat;
            chatInfo = local.full;
            sortedUsers = new ArrayList<>();
            participantsMap = null;
        } else if (userId != 0) {
            dialogId = arguments.getLong("dialog_id", 0);''')
    patch('if ((userId == selfId || dialogId == selfId) && !myProfile)', 'if (local == null && (userId == selfId || dialogId == selfId) && !myProfile)')
    patch('if (userId == getUserConfig().clientUserId && !myProfile)', 'if (local == null && userId == getUserConfig().clientUserId && !myProfile)')
    # The stock shared-media layout expects data arrays even when its tab is absent.
    replace(shared,'''            parentFragment = fragment;
            if (fragment instanceof ChatActivityInterface) {''','''            parentFragment = fragment;
            boolean archive = fragment instanceof ProfileActivity && ((ProfileActivity) fragment).isArchiveProfile();
            if (archive) {
                dialogId = ((ProfileActivity) fragment).getDialogId();
            } else if (fragment instanceof ChatActivityInterface) {''')
    replace(shared,'''            loadMediaCounts();

            if (parentFragment == null) {''','''            if (archive) {
                observersGroup = null;
                return;
            }
            loadMediaCounts();

            if (parentFragment == null) {''')
    begin('private void updateNotifications(boolean updateList) {','if (local != null) return;')
    begin('private void setActionsMode() {','if (local != null) return;')
    begin('private void updateItemsUsername() {','if (local != null) return;')
    begin('private int getActionsExtraHeight(boolean withPills) {','if (local != null) return 0;')
    begin('private void createActionBarMenu(boolean animated) {','if (local != null) { updateHeaderItems(false); return; }')
    begin('private void updateHeaderItems(boolean animated) {','''if (local != null) {
            if (sharedMediaLayout != null) sharedMediaLayout.setSimpleMenuItemsAllowed(false, false);
            if (otherItem != null) otherItem.setVisibility(View.GONE);
            if (callItem != null) callItem.setVisibility(View.GONE);
            if (videoCallItem != null) videoCallItem.setVisibility(View.GONE);
            if (editItem != null) editItem.setVisibility(View.GONE);
            return;
        }''')
    patch('''        visibleSortedUsers.clear();

        boolean hasMedia = false;''','''        visibleSortedUsers.clear();
        if (local != null) {
            emptyRow2 = rowCount++;
            usernameRow = rowCount++;
            locationRow = rowCount++;
            channelInfoRow = rowCount++;
            infoSectionRow = rowCount++;
            return;
        }

        boolean hasMedia = false;''')
    patch('''                    } else if (position == usernameRow) {
                        String username = null;''','''                    } else if (local != null && position == usernameRow) {
                        detailCell.setTextAndValue(local.handle, local.posts, true);
                    } else if (local != null && position == locationRow) {
                        detailCell.setTextAndValue(local.source, local.observed, true);
                    } else if (position == usernameRow) {
                        String username = null;''')
    patch('aboutLinkCell.setTextAndValue(text, LocaleController.getString(R.string.DescriptionPlaceholder), ChatObject.isChannel(currentChat) && !currentChat.megagroup);',
          '''if (local != null) {
                            aboutLinkCell.setTextAndValue(text, local.photo == null ? "توضیحات • تصویر در دسترس نیست" : "توضیحات", false);
                            aboutLinkCell.setMoreButtonDisabled(true);
                        } else aboutLinkCell.setTextAndValue(text, LocaleController.getString(R.string.DescriptionPlaceholder), ChatObject.isChannel(currentChat) && !currentChat.megagroup);''')
    patch('''            TLGen_Chat chat = getMessagesController().getChat(chatId);
            if (chat != null) {
                currentChat = chat;''','''            TLGen_Chat chat = local == null ? getMessagesController().getChat(chatId) : local.chat;
            if (chat != null) {
                currentChat = chat;''')
    patch('profileStatusText = appendCommunityHiddenRow(profileStatusString);\n                photoDescriptionText = null;','profileStatusText = local == null ? appendCommunityHiddenRow(profileStatusString) : local.status;\n                photoDescriptionText = null;')
    patch('avatarImage.setImage(videoLocation, filter, thumbLocation, "50_50", avatarDrawable, chat);','''if (local != null && local.photo != null) avatarImage.setImageBitmap(local.photo);
                else avatarImage.setImage(videoLocation, filter, thumbLocation, "50_50", avatarDrawable, chat);''')
    patch('''        setupHeaderGlass();

        ViewCompat.setOnApplyWindowInsetsListener(fragmentView, this::onApplyWindowInsets);''','''        setupHeaderGlass();
        if (local != null) {
            if (actionsView != null) actionsView.setVisibility(View.GONE);
            writeButton.setVisibility(View.GONE);
            avatarImage.setOnClickListener(null);
            avatarImage.setOnLongClickListener(null);
            listView.setOnItemClickListener((view, position, x, y) -> {});
            listView.setOnItemLongClickListener((RecyclerListView.OnItemLongClickListener) null);
            updateHeaderItems(false);
        }

        ViewCompat.setOnApplyWindowInsetsListener(fragmentView, this::onApplyWindowInsets);''')
