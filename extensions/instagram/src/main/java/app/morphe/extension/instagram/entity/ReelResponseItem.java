/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.entity;


public class ReelResponseItem extends Entity {
    public ReelResponseItem(Object obj) {
        super(obj);
    }

    public String getReelType() throws Exception {
        Enum reelTypeEnum = (Enum) super.getMethod("methodName");
        return reelTypeEnum.toString();
    }

    public UserData getUserData() throws Exception {
        Object userDataObject = super.getMethod("methodName");
        return userDataObject == null ? null : new UserData(userDataObject);
    }

    public int getMediaCount() throws Exception {
        return (Integer) super.getMethod("methodName");
    }
}
