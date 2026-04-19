// IShelterHostService.aidl
// Implemented by ShelterHostService running in the MAIN profile.
// The work-profile ShelterService connects to this and registers its own binder,
// so the main-profile UI can then retrieve it from ShelterHostService locally.
package com.shelterpro;

import com.shelterpro.IShelterService;

interface IShelterHostService {

    // Work-profile service calls this to hand its binder to the main profile
    oneway void registerWorkProfileService(IShelterService service);

    // Main-profile UI calls this to retrieve the stored work-profile binder
    IShelterService getWorkProfileService();

    // Returns true if a live work-profile service binder is available
    boolean isConnected();
}
